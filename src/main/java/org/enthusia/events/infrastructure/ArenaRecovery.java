package org.enthusia.events.infrastructure;

import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.scheduler.BukkitTask;
import org.enthusia.events.EnthusiaEventsPlugin;
import org.enthusia.events.event.*;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * One global recovery lease. Baselines are sparse (EE-ARENA-4): only non-air
 * cells are stored, and restoration diffs the region against the baseline —
 * changed or missing stored cells are rewritten, blocks placed into captured
 * air are cleared, matching cells are left alone. Legacy dense baselines
 * (EE-ARENA-2/3) still decode and restore through the original replay path,
 * so a pending baseline written by an older build is never stranded.
 */
// Nullable lease/task references are cleared only after cancellation or acknowledged recovery.
@SuppressWarnings("PMD.NullAssignment")
public final class ArenaRecovery {
    private static final String CURRENT_SCHEMA = "EE-ARENA-4";
    private static final String LEGACY_SCHEMA = "EE-ARENA-3";
    private static final String OLDEST_SCHEMA = "EE-ARENA-2";
    private static final int MAX_FILE_BYTES = 16 * 1024 * 1024;
    private static final int MAX_LEGACY_CELLS = 50_000;
    static final int MAX_STORED_CELLS = 2_000_000;
    static final long MAX_SCAN_VOLUME = 100_000_000L;
    static final int DEFAULT_STORED_LIMIT = 1_000_000;
    static final int DEFAULT_BLOCKS_PER_TICK = 8_192;
    private static final int LEGACY_DEFAULT_STORED_LIMIT = 20_000;
    private static final int LEGACY_DEFAULT_BLOCKS_PER_TICK = 128;
    private static final int MAX_BLOCKS_PER_TICK = 32_768;
    private static final String TILE_UNKNOWN = "\u0000tile-unknown";
    private final EnthusiaEventsPlugin plugin;
    private final Path pending;
    private Baseline baseline;
    private UUID preparedSession;
    private BukkitTask work;
    private boolean writing;
    private boolean restoreAfterWrite;
    private String failure;
    private Capture activeCapture;
    private SparseRestore activeRestore;
    private volatile boolean closed;

    public ArenaRecovery(EnthusiaEventsPlugin plugin) {
        this.plugin = plugin;
        pending = plugin.getDataFolder().toPath().resolve("recovery/arena/pending.bin");
        logMigratedDefaults();
        if (Files.exists(pending)) {
            try { baseline = decode(Files.readAllBytes(checkedFile())); failure = "Unfinished baseline found on startup; inspect then retry."; }
            catch (IOException | RuntimeException ex) { failure = "Unreadable baseline retained: " + ex.getClass().getSimpleName(); }
        }
    }
    private void logMigratedDefaults() {
        var config = plugin.getConfig();
        boolean limit = config.getInt("recovery.arena.max-blocks", DEFAULT_STORED_LIMIT) == LEGACY_DEFAULT_STORED_LIMIT;
        boolean budget = config.getInt("recovery.arena.blocks-per-tick", DEFAULT_BLOCKS_PER_TICK) == LEGACY_DEFAULT_BLOCKS_PER_TICK;
        if ((limit || budget) && plugin.getLogger() != null) {
            plugin.getLogger().info("Arena recovery: the shipped defaults for recovery.arena.max-blocks and"
                    + " recovery.arena.blocks-per-tick now use the sparse-capture meanings (max-blocks counts"
                    + " stored non-air blocks), so the new defaults apply (max-blocks=" + DEFAULT_STORED_LIMIT
                    + ", blocks-per-tick=" + DEFAULT_BLOCKS_PER_TICK + "). Set either key explicitly to keep your own value.");
        }
    }
    /** Stored (non-air) blocks a baseline may hold; the old shipped default migrates to the new one. */
    static int storedBlockLimit(org.bukkit.configuration.file.FileConfiguration config) {
        int raw = config.getInt("recovery.arena.max-blocks", DEFAULT_STORED_LIMIT);
        if (raw == LEGACY_DEFAULT_STORED_LIMIT) return DEFAULT_STORED_LIMIT;
        return Math.clamp(raw, 1, MAX_STORED_CELLS);
    }
    /** Cells processed per tick; the old shipped default migrates to the new one. */
    static int blocksPerTick(org.bukkit.configuration.file.FileConfiguration config) {
        int raw = config.getInt("recovery.arena.blocks-per-tick", DEFAULT_BLOCKS_PER_TICK);
        if (raw == LEGACY_DEFAULT_BLOCKS_PER_TICK) return DEFAULT_BLOCKS_PER_TICK;
        return Math.clamp(raw, 1, MAX_BLOCKS_PER_TICK);
    }
    private Path checkedFile() throws IOException {
        if (Files.size(pending) > MAX_FILE_BYTES) throw new IOException("Oversized baseline");
        return pending;
    }
    public boolean enabled(EventType type) {
        return plugin.getConfig().getBoolean("recovery.arena.enabled", false)
                && Set.of(EventType.RUNNER, EventType.SPLEEF, EventType.SPLEGG, EventType.BLOCK_PARTY, EventType.SKYWARS, EventType.BEDWARS, EventType.SPEEDBUILDERS).contains(type);
    }
    public boolean blocked() { return work != null || writing || baseline != null || failure != null || Files.exists(pending); }
    public boolean prepared(EventSession session) { return baseline != null && session.id().equals(preparedSession) && work == null && !writing && failure == null; }
    public boolean quarantine() { return blocked() && preparedSession == null; }
    public String status() { return "Arena recovery: " + (blocked() ? "leased/quarantined" : "clear") + "; "
            + (baseline == null ? "no decoded baseline" : "session=" + baseline.session() + " world=" + baseline.world() + " blocks=" + baseline.cells().size()
                    + (baseline.sparse() ? " stored (sparse)" : " (legacy full capture)"))
            + "; failure=" + (failure == null ? "none" : failure); }

    public void prepare(EventSession session, Runnable ready, Consumer<String> failed) {
        if (closed) { failed.accept("Recovery service is shutting down"); return; }
        if (blocked()) { failed.accept(status()); return; }
        Capture capture;
        try { capture = prepareCapture(session); }
        catch (IOException failure) { failed.accept(failure.getMessage()); return; }
        restoreAfterWrite = false;
        activeCapture = capture;
        work = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> captureTick(capture, ready, failed), 1L, 1L);
    }
    private Capture prepareCapture(EventSession session) throws IOException {
        EventMap map = session.selectedMap();
        CuboidRegion region = map == null ? null : map.region();
        World world = region == null ? null : plugin.getServer().getWorld(region.worldName());
        if (world == null) throw new IOException("Original world unavailable");
        if (!integerBounds(region)) throw new IOException("Recovery requires finite integer region corners");
        long dx = (long) Math.floor(region.maxX()) - (long) Math.floor(region.minX()) + 1;
        long dy = (long) Math.floor(region.maxY()) - (long) Math.floor(region.minY()) + 1;
        long dz = (long) Math.floor(region.maxZ()) - (long) Math.floor(region.minZ()) + 1;
        if (dx < 1 || dy < 1 || dz < 1 || !withinScanVolume(dx, dy, dz)) {
            throw new IOException("Recovery region too large to scan (" + dx + "x" + dy + "x" + dz + "; limit " + MAX_SCAN_VOLUME + " cells)");
        }
        if (region.minY() < world.getMinHeight() || region.maxY() >= world.getMaxHeight()) {
            throw new IOException("Recovery region outside the world's height range");
        }
        return new Capture(session, map, region, world, new Scanner(plugin, world, Geometry.of(region)), storedBlockLimit(plugin.getConfig()));
    }
    /** Overflow-safe volume check against the scan ceiling. */
    static boolean withinScanVolume(long dx, long dy, long dz) {
        if (dx > MAX_SCAN_VOLUME || dy > MAX_SCAN_VOLUME || dz > MAX_SCAN_VOLUME) return false;
        return dx * dy <= MAX_SCAN_VOLUME / dz;
    }
    private void captureTick(Capture capture, Runnable ready, Consumer<String> failed) {
        try {
            boolean done = capture.scanner.advance(batchBudget(), (block, x, y, z) -> captureCell(capture, block, x, y, z));
            if (!done) return;
            cancelWork();
            capture.scanner.close();
            activeCapture = null;
            capture.cells.sort(Comparator.comparingInt(cell -> capture.geometry.index(cell.x(), cell.y(), cell.z())));
            Baseline captured = new Baseline(capture.session.id(), capture.world.getUID(), capture.map.eventType(), capture.map.id(), capture.region, List.copyOf(capture.cells), true);
            publishCapture(captured, ready, failed);
        } catch (IOException | RuntimeException ex) {
            cancelWork(); capture.scanner.close(); activeCapture = null;
            failure = "Preparation rejected: " + ex.getMessage(); failed.accept(failure);
        }
    }
    private int batchBudget() { return blocksPerTick(plugin.getConfig()); }
    private void captureCell(Capture capture, Block block, int x, int y, int z) throws IOException {
        String data = nonAirData(block);
        if (data == null) return;
        String tile = ContainerCodec.capture(block.getState());
        // Sparse-format accounting: each distinct block-data string is paid
        // once (palette), each stored cell costs a few varint bytes, and a
        // tile payload is stored verbatim per cell. (The dense format paid
        // the full string per cell; that estimate refused real arenas whose
        // actual sparse payload is a few MB.)
        if (capture.paletteSeen.add(data)) capture.bytes += data.length() + 16L;
        capture.bytes += 8L + (tile.isEmpty() ? 0L : tile.length() * 3L + 8L);
        if (tile.length() > 2 * 1024 * 1024 || capture.bytes > MAX_FILE_BYTES - 128) throw new IOException("Baseline payload budget exceeded");
        if (capture.cells.size() >= capture.limit) {
            throw new IOException("Recovery baseline would store more than " + capture.limit
                    + " blocks (recovery.arena.max-blocks counts stored non-air blocks); shrink the region or raise the limit");
        }
        capture.cells.add(new Cell(x, y, z, data, tile));
    }
    private static boolean isAirData(String data) {
        return data.equals("minecraft:air") || data.equals("minecraft:cave_air") || data.equals("minecraft:void_air");
    }
    /** The block's data string, or null when the cell is any kind of air. */
    private static String nonAirData(Block block) {
        // The block-data string is the ground truth (and the only check the
        // unit-test doubles support); the material is a fallback for a null
        // string, which a live server never produces.
        String data = block.getBlockData().getAsString();
        if (data != null) return isAirData(data) ? null : data;
        Material type = block.getType();
        return type == null || type.isAir() ? null : block.getBlockData().getAsString();
    }
    private void publishCapture(Baseline captured, Runnable ready, Consumer<String> failed) {
        writing = true;
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            String result = writeCapture(captured);
            if (closed) return;
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (closed) return;
                writing = false;
                if (!result.isEmpty()) { failure = result; failed.accept(result); return; }
                baseline = captured; preparedSession = captured.session();
                if (restoreAfterWrite) retry(); else ready.run();
            });
        });
    }
    private String writeCapture(Baseline captured) {
        try { AtomicFiles.replace(pending, encode(captured)); return ""; }
        catch (IOException | RuntimeException ex) { return "Baseline commit failed: " + ex.getClass().getSimpleName(); }
    }
    private static final class Capture {
        private final EventSession session;
        private final EventMap map;
        private final CuboidRegion region;
        private final World world;
        private final Geometry geometry;
        private final Scanner scanner;
        private final int limit;
        private final List<Cell> cells = new ArrayList<>();
        private final Set<String> paletteSeen = new HashSet<>();
        private long bytes = 1024;
        private Capture(EventSession session, EventMap map, CuboidRegion region, World world, Scanner scanner, int limit) {
            this.session = session; this.map = map; this.region = region; this.world = world;
            this.geometry = scanner.geometry; this.scanner = scanner; this.limit = limit;
        }
    }

    /** Region geometry in whole cells; linear index runs x, then y, then z. */
    private record Geometry(int minX, int minY, int minZ, long dx, long dy, long dz, long volume) {
        static Geometry of(CuboidRegion region) {
            long dx = (long) Math.floor(region.maxX()) - (long) Math.floor(region.minX()) + 1;
            long dy = (long) Math.floor(region.maxY()) - (long) Math.floor(region.minY()) + 1;
            long dz = (long) Math.floor(region.maxZ()) - (long) Math.floor(region.minZ()) + 1;
            return new Geometry((int) Math.floor(region.minX()), (int) Math.floor(region.minY()), (int) Math.floor(region.minZ()),
                    dx, dy, dz, dx * dy * dz);
        }
        int maxX() { return (int) (minX + dx - 1); }
        int maxY() { return (int) (minY + dy - 1); }
        int maxZ() { return (int) (minZ + dz - 1); }
        int index(int x, int y, int z) { return (int) (((z - minZ) * dy + (y - minY)) * dx + (x - minX)); }
        int xOf(int index) { return minX + (int) (index % dx); }
        int yOf(int index) { return minY + (int) (index / dx % dy); }
        int zOf(int index) { return minZ + (int) (index / (dx * dy)); }
    }

    @FunctionalInterface
    private interface CellVisitor { void visit(Block block, int x, int y, int z) throws IOException; }

    /**
     * Walks a region one chunk column at a time. Columns are loaded through
     * Paper's async chunk API (never a synchronous main-thread load) and held
     * with a plugin chunk ticket while visited, then released. Loads run
     * ahead of the scan in a small prefetch window: loading one column at a
     * time and idling between loads made a 20M-cell region take many minutes
     * of pure load latency, so up to {@link #PREFETCH_COLUMNS} loads are in
     * flight while the current column is scanned.
     */
    private static final class Scanner {
        private static final int PREFETCH_COLUMNS = 8;
        private final EnthusiaEventsPlugin plugin;
        private final World world;
        private final Geometry geometry;
        private final int firstChunkX, lastChunkX, firstChunkZ, lastChunkZ;
        private int chunkX, chunkZ;
        private int clipMinX, clipMaxX, clipMinZ, clipMaxZ;
        private int x, y, z;
        private Chunk chunk;
        private boolean columnOpen;
        private IOException loadFailure;
        private boolean finished;
        /** Columns in visit order whose loads have been issued; the head is next to scan. */
        private final Deque<ColumnLoad> window = new ArrayDeque<>();
        private int nextChunkX, nextChunkZ;
        private boolean allQueued;
        private static final class ColumnLoad {
            private final int chunkX, chunkZ;
            private Chunk chunk;
            private boolean arrived, failed;
            private ColumnLoad(int chunkX, int chunkZ) { this.chunkX = chunkX; this.chunkZ = chunkZ; }
        }
        private Scanner(EnthusiaEventsPlugin plugin, World world, Geometry geometry) {
            this.plugin = plugin; this.world = world; this.geometry = geometry;
            firstChunkX = geometry.minX() >> 4; lastChunkX = geometry.maxX() >> 4;
            firstChunkZ = geometry.minZ() >> 4; lastChunkZ = geometry.maxZ() >> 4;
            chunkX = firstChunkX; chunkZ = firstChunkZ;
            nextChunkX = firstChunkX; nextChunkZ = firstChunkZ;
        }
        /** Advances up to {@code budget} cells; returns true once every cell was visited. */
        boolean advance(int budget, CellVisitor visitor) throws IOException {
            int used = 0;
            while (used < budget) {
                if (finished) return true;
                if (loadFailure != null) throw loadFailure;
                if (!columnOpen) {
                    openColumn();
                    if (loadFailure != null) throw loadFailure;
                    if (!columnOpen) return false; // head column still loading; prefetches are in flight
                    continue;
                }
                visitor.visit(world.getBlockAt(x, y, z), x, y, z);
                used++;
                step();
            }
            return finished;
        }
        private void step() {
            if (++x <= clipMaxX) return;
            x = clipMinX;
            if (++y <= geometry.maxY()) return;
            y = geometry.minY();
            if (++z <= clipMaxZ) return;
            closeColumn();
            if (++chunkX <= lastChunkX) return;
            chunkX = firstChunkX;
            if (++chunkZ <= lastChunkZ) return;
            finished = true;
        }
        private void openColumn() {
            ensureWindow();
            ColumnLoad head = window.peekFirst();
            if (head == null) { if (allQueued) finished = true; return; }
            if (head.failed) {
                loadFailure = new IOException("Recovery chunk " + head.chunkX + "," + head.chunkZ + " could not be loaded");
                return;
            }
            if (!head.arrived) return;
            window.pollFirst();
            chunk = head.chunk;
            clipMinX = Math.max(geometry.minX(), head.chunkX << 4);
            clipMaxX = Math.min(geometry.maxX(), (head.chunkX << 4) + 15);
            clipMinZ = Math.max(geometry.minZ(), head.chunkZ << 4);
            clipMaxZ = Math.min(geometry.maxZ(), (head.chunkZ << 4) + 15);
            x = clipMinX; y = geometry.minY(); z = clipMinZ;
            columnOpen = true;
            ensureWindow();
        }
        /** Issues loads, in visit order, until the prefetch window is full or every column is queued. */
        private void ensureWindow() {
            while (!allQueued && window.size() < PREFETCH_COLUMNS) {
                ColumnLoad load = new ColumnLoad(nextChunkX, nextChunkZ);
                window.addLast(load);
                if (nextChunkX < lastChunkX) nextChunkX++;
                else if (nextChunkZ < lastChunkZ) { nextChunkX = firstChunkX; nextChunkZ++; }
                else allQueued = true;
                issueLoad(load);
            }
        }
        private void issueLoad(ColumnLoad load) {
            if (world.isChunkLoaded(load.chunkX, load.chunkZ)) {
                load.chunk = world.getChunkAt(load.chunkX, load.chunkZ);
                if (load.chunk != null) load.chunk.addPluginChunkTicket(plugin);
                load.arrived = true;
                return;
            }
            CompletableFuture<Chunk> future = world.getChunkAtAsync(load.chunkX, load.chunkZ, true);
            if (future == null) { load.failed = true; return; }
            future.whenComplete((loaded, error) -> plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (error != null || loaded == null) { load.failed = true; return; }
                if (finished) return; // scanner closed; leave the chunk unticketed to unload naturally
                load.chunk = loaded;
                load.chunk.addPluginChunkTicket(plugin);
                load.arrived = true;
            }));
        }
        private void closeColumn() {
            if (chunk != null) { chunk.removePluginChunkTicket(plugin); chunk = null; }
            columnOpen = false;
        }
        void close() {
            closeColumn();
            for (ColumnLoad load : window) {
                if (load.chunk != null) { load.chunk.removePluginChunkTicket(plugin); load.chunk = null; }
            }
            window.clear();
            finished = true;
        }
    }

    public void reset() {
        if (closed) return;
        preparedSession = null;
        if (writing) { restoreAfterWrite = true; return; }
        if (work != null && baseline == null) {
            cancelWork();
            if (activeCapture != null) { activeCapture.scanner.close(); activeCapture = null; }
            return;
        }
        if (baseline != null && work == null) retry();
    }
    public void retry() {
        if (busy()) return;
        if (baseline == null && !Files.exists(pending)) { failure = null; return; }
        if (!loadPendingBaseline()) return;
        Baseline restoring = baseline;
        World world = plugin.getServer().getWorld(restoring.world());
        if (world == null) { failure = "Original world UUID unavailable; load it before retry"; return; }
        if (!restoringIdentityMatches(restoring)) return;
        preparedSession = null;
        failure = null;
        if (restoring.sparse()) {
            SparseRestore restore = new SparseRestore(plugin, restoring, world);
            activeRestore = restore;
            work = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> sparseTick(restore), 1L, 1L);
        } else {
            Replay replay = new Replay(restoring, world);
            work = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> replayTick(replay), 1L, 1L);
        }
    }
    private boolean busy() { return closed || writing || work != null; }
    private boolean restoringIdentityMatches(Baseline restoring) {
        EventMap configured = plugin.maps().find(restoring.type(), restoring.map()).orElse(null);
        if (configured == null || !Objects.equals(configured.region(), restoring.region())) {
            failure = "Arena identity/bounds changed; restore original setup and inspect before retry"; return false;
        }
        return true;
    }
    private boolean loadPendingBaseline() {
        if (baseline != null) return true;
        try { baseline = decode(Files.readAllBytes(checkedFile())); return true; }
        catch (IOException | RuntimeException ex) { failure = "Baseline still unreadable; retained original bytes"; return false; }
    }

    // ---- Sparse restore: scan, diff, write, verify. ----

    private void sparseTick(SparseRestore restore) {
        try {
            if (restore.phase == 0) {
                boolean done = restore.scanner.advance(batchBudget(), (block, x, y, z) -> scanCell(restore, block, x, y, z));
                if (!done) return;
                restore.scanner.close();
                restore.writes = buildWrites(restore);
                restore.phase = 1;
                return;
            }
            if (!applyWrites(restore, restore.phase == 2)) return;
            if (restore.phase == 1) { restore.phase = 2; restore.writeCursor = 0; return; }
            cancelWork();
            restore.closeGate();
            activeRestore = null;
            publishCompletion(restore.baseline);
        } catch (IOException | RuntimeException ex) {
            cancelWork(); restore.scanner.close(); restore.closeGate(); activeRestore = null; failure = ex.getMessage();
        }
    }
    private void scanCell(SparseRestore restore, Block block, int x, int y, int z) {
        String data = nonAirData(block);
        if (data == null) return;
        int index = restore.geometry.index(x, y, z);
        restore.currentData.put(index, data);
        Cell base = restore.baselineByIndex.get(index);
        if (base != null && !base.tile().isEmpty()) {
            String tile;
            try { tile = ContainerCodec.capture(block.getState()); }
            catch (IOException unsupported) { tile = TILE_UNKNOWN; }
            restore.currentTiles.put(index, tile);
        }
    }
    private List<Write> buildWrites(SparseRestore restore) {
        List<Write> writes = new ArrayList<>();
        for (Map.Entry<Integer, Cell> entry : restore.baselineByIndex.entrySet()) {
            int index = entry.getKey();
            Cell cell = entry.getValue();
            String current = restore.currentData.get(index);
            if (current == null || !current.equals(cell.data())) writes.add(new Write(index, cell, WriteKind.SET));
            else if (!cell.tile().isEmpty() && !cell.tile().equals(restore.currentTiles.get(index))) writes.add(new Write(index, cell, WriteKind.TILE));
        }
        for (Integer index : restore.currentData.keySet()) {
            if (!restore.baselineByIndex.containsKey(index)) writes.add(new Write(index, null, WriteKind.CLEAR));
        }
        writes.sort(Comparator.comparingInt(Write::index));
        return writes;
    }
    /** Applies (or verifies) writes until the per-tick budget runs out; false while more remain. */
    private boolean applyWrites(SparseRestore restore, boolean verifying) throws IOException {
        int budget = batchBudget();
        int used = 0;
        while (restore.writeCursor < restore.writes.size()) {
            Write write = restore.writes.get(restore.writeCursor);
            if (!restore.gate(restore.geometry.xOf(write.index()), restore.geometry.zOf(write.index()))) return false;
            if (used >= budget) return false;
            if (verifying) verifyWrite(restore, write); else applyWrite(restore, write);
            restore.writeCursor++;
            used++;
        }
        restore.closeGate();
        return true;
    }
    private void applyWrite(SparseRestore restore, Write write) throws IOException {
        int x = restore.geometry.xOf(write.index()), y = restore.geometry.yOf(write.index()), z = restore.geometry.zOf(write.index());
        if (y < restore.world.getMinHeight() || y >= restore.world.getMaxHeight()) throw new IOException("World height changed; manual reconciliation required");
        Block block = restore.world.getBlockAt(x, y, z);
        switch (write.kind()) {
            case SET -> {
                block.setBlockData(plugin.getServer().createBlockData(write.cell().data()), false);
                if (!write.cell().tile().isEmpty()) ContainerCodec.apply(block, write.cell().tile());
            }
            case TILE -> ContainerCodec.apply(block, write.cell().tile());
            case CLEAR -> block.setBlockData(plugin.getServer().createBlockData("minecraft:air"), false);
        }
    }
    private void verifyWrite(SparseRestore restore, Write write) throws IOException {
        int x = restore.geometry.xOf(write.index()), y = restore.geometry.yOf(write.index()), z = restore.geometry.zOf(write.index());
        Block block = restore.world.getBlockAt(x, y, z);
        if (write.kind() == WriteKind.CLEAR) {
            if (!isAirData(block.getBlockData().getAsString())) throw new IOException("Block/tile verification failed");
            return;
        }
        verifyCell(block, write.cell());
    }
    private enum WriteKind { SET, TILE, CLEAR }
    private record Write(int index, Cell cell, WriteKind kind) { }
    private static final class SparseRestore {
        private final EnthusiaEventsPlugin plugin;
        private final Baseline baseline;
        private final World world;
        private final Geometry geometry;
        private final Scanner scanner;
        private final Map<Integer, Cell> baselineByIndex = new TreeMap<>();
        private final Map<Integer, String> currentData = new HashMap<>();
        private final Map<Integer, String> currentTiles = new HashMap<>();
        private List<Write> writes = List.of();
        private int writeCursor;
        private int phase;
        private Chunk gateChunk;
        private int gateChunkX, gateChunkZ;
        private boolean gateOpen, gateLoading;
        private IOException gateFailure;
        private SparseRestore(EnthusiaEventsPlugin plugin, Baseline baseline, World world) {
            this.plugin = plugin; this.baseline = baseline; this.world = world;
            geometry = Geometry.of(baseline.region());
            scanner = new Scanner(plugin, world, geometry);
            for (Cell cell : baseline.cells()) baselineByIndex.put(geometry.index(cell.x(), cell.y(), cell.z()), cell);
        }
        /** True once the chunk column holding (blockX, blockZ) is loaded and held; false while it loads. */
        boolean gate(int blockX, int blockZ) throws IOException {
            int cx = blockX >> 4, cz = blockZ >> 4;
            if (gateFailure != null) throw gateFailure;
            if (gateOpen && gateChunkX == cx && gateChunkZ == cz) return true;
            if (gateLoading) return false;
            closeGate();
            if (world.isChunkLoaded(cx, cz)) { attachGate(world.getChunkAt(cx, cz), cx, cz); return true; }
            gateLoading = true;
            CompletableFuture<Chunk> future = world.getChunkAtAsync(cx, cz, true);
            if (future == null) throw new IOException("Restore chunk " + cx + "," + cz + " could not be loaded");
            future.whenComplete((loaded, error) -> plugin.getServer().getScheduler().runTask(plugin, () -> {
                gateLoading = false;
                if (error != null || loaded == null) gateFailure = new IOException("Restore chunk " + cx + "," + cz + " could not be loaded");
                else attachGate(loaded, cx, cz);
            }));
            return false;
        }
        private void attachGate(Chunk loaded, int cx, int cz) {
            gateChunk = loaded;
            if (gateChunk != null) gateChunk.addPluginChunkTicket(plugin);
            gateChunkX = cx; gateChunkZ = cz; gateOpen = true;
        }
        void closeGate() {
            if (gateChunk != null) { gateChunk.removePluginChunkTicket(plugin); gateChunk = null; }
            gateOpen = false;
        }
    }

    // ---- Legacy dense restore: the original replay, kept for EE-ARENA-2/3 baselines. ----

    private void replayTick(Replay replay) {
        try {
            int budget = batchBudget();
            for (int n = 0; n < budget && replay.cursor < replay.baseline.cells().size(); n++, replay.cursor++)
                replayCell(replay.world, replay.baseline.cells().get(replay.cursor), replay.verifying);
            if (replay.cursor < replay.baseline.cells().size()) return;
            if (!replay.verifying) { replay.verifying = true; replay.cursor = 0; return; }
            cancelWork();
            publishCompletion(replay.baseline);
        } catch (IOException | RuntimeException ex) { cancelWork(); failure = ex.getMessage(); }
    }
    private void replayCell(World world, Cell cell, boolean verifying) throws IOException {
        if (cell.y() < world.getMinHeight() || cell.y() >= world.getMaxHeight()) throw new IOException("World height changed; manual reconciliation required");
        if (!world.isChunkLoaded(cell.x() >> 4, cell.z() >> 4)) throw new IOException("Restore chunk unloaded; load it and retry");
        var block = world.getBlockAt(cell.x(), cell.y(), cell.z());
        if (!verifying) {
            ContainerCodec.capture(block.getState());
            block.setBlockData(plugin.getServer().createBlockData(cell.data()), false);
            if (!cell.tile().isEmpty()) ContainerCodec.apply(block, cell.tile());
        }
        verifyCell(block, cell);
    }
    private static void verifyCell(org.bukkit.block.Block block, Cell cell) throws IOException {
        if (!block.getBlockData().getAsString().equals(cell.data()) || !ContainerCodec.capture(block.getState()).equals(cell.tile()))
            throw new IOException("Block/tile verification failed");
    }
    private static final class Replay {
        private final Baseline baseline;
        private final World world;
        private int cursor;
        private boolean verifying;
        private Replay(Baseline baseline, World world) { this.baseline = baseline; this.world = world; }
    }

    // ---- Completion, shutdown. ----

    private void publishCompletion(Baseline restoring) {
        writing = true;
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            String result = moveCompletion(restoring);
            if (closed) return;
            plugin.getServer().getScheduler().runTask(plugin, () -> acknowledgeCompletion(result));
        });
    }
    private String moveCompletion(Baseline restoring) {
        try { Files.move(pending, pending.resolveSibling(restoring.session() + ".complete.bin"), StandardCopyOption.ATOMIC_MOVE); return ""; }
        catch (IOException | RuntimeException ex) { return "Restored but completion publication failed; retry required"; }
    }
    private void acknowledgeCompletion(String result) {
        if (closed) return;
        writing = false;
        failure = result.isEmpty() ? null : result;
        if (result.isEmpty()) baseline = null;
    }
    public void shutdown() {
        closed = true;
        cancelWork();
        if (activeCapture != null) { activeCapture.scanner.close(); activeCapture = null; }
        if (activeRestore != null) { activeRestore.scanner.close(); activeRestore.closeGate(); activeRestore = null; }
        preparedSession = null;
    }
    private void cancelWork() { if (work != null) { work.cancel(); work = null; } }

    // ---- Encoding: EE-ARENA-4 sparse (palette + index deltas); EE-ARENA-2/3 dense decode. ----

    private static byte[] encode(Baseline baseline) throws IOException {
        if (!baseline.sparse()) throw new IOException("Only sparse baselines are written");
        Geometry geometry = Geometry.of(baseline.region());
        List<Cell> cells = new ArrayList<>(baseline.cells());
        cells.sort(Comparator.comparingInt(cell -> geometry.index(cell.x(), cell.y(), cell.z())));
        List<String> palette = cells.stream().map(Cell::data).distinct().sorted().toList();
        Map<String, Integer> paletteIndex = new HashMap<>();
        for (int i = 0; i < palette.size(); i++) paletteIndex.put(palette.get(i), i);
        ByteArrayOutputStream payload = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(payload)) {
            writeHeader(out, baseline);
            out.writeInt(palette.size());
            for (String data : palette) out.writeUTF(data);
            out.writeInt(cells.size());
            int previous = -1;
            for (Cell cell : cells) {
                int index = geometry.index(cell.x(), cell.y(), cell.z());
                writeVarInt(out, index - previous - 1);
                writeVarInt(out, paletteIndex.get(cell.data()));
                previous = index;
            }
            out.writeInt((int) cells.stream().filter(cell -> !cell.tile().isEmpty()).count());
            int ordinal = 0;
            for (Cell cell : cells) {
                if (!cell.tile().isEmpty()) {
                    writeVarInt(out, ordinal);
                    byte[] tile = cell.tile().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    out.writeInt(tile.length);
                    out.write(tile);
                }
                ordinal++;
            }
        }
        return envelope(payload.toByteArray());
    }
    private static void writeHeader(DataOutputStream out, Baseline baseline) throws IOException {
        out.writeUTF(CURRENT_SCHEMA); out.writeUTF(baseline.session().toString()); out.writeUTF(baseline.world().toString());
        out.writeUTF(baseline.type().name()); out.writeUTF(baseline.map());
        CuboidRegion r = baseline.region(); out.writeUTF(r.worldName());
        out.writeDouble(r.minX()); out.writeDouble(r.minY()); out.writeDouble(r.minZ());
        out.writeDouble(r.maxX()); out.writeDouble(r.maxY()); out.writeDouble(r.maxZ());
    }
    private static byte[] envelope(byte[] bytes) throws IOException {
        if (bytes.length > MAX_FILE_BYTES - 128) throw new IOException("Baseline too large");
        ByteArrayOutputStream envelope = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(envelope)) { out.writeUTF(PlayerSnapshotArchive.digest(bytes)); out.writeInt(bytes.length); out.write(bytes); }
        return envelope.toByteArray();
    }
    private static void writeVarInt(DataOutputStream out, int value) throws IOException {
        int remaining = value;
        while (true) {
            if ((remaining & ~0x7F) == 0) { out.writeByte(remaining); return; }
            out.writeByte((remaining & 0x7F) | 0x80);
            remaining >>>= 7;
        }
    }
    private static int readVarInt(DataInputStream in) throws IOException {
        int value = 0;
        int shift = 0;
        while (true) {
            int b = in.readByte();
            value |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return value;
            shift += 7;
            if (shift > 28) throw new IOException("Invalid varint");
        }
    }
    private static Baseline decode(byte[] envelope) throws IOException {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(envelope))) {
            String hash = in.readUTF(); int size = in.readInt();
            if (size < 1 || size > MAX_FILE_BYTES || size != in.available()) throw new IOException("Invalid baseline length");
            byte[] payload = in.readNBytes(size);
            if (!hash.equals(PlayerSnapshotArchive.digest(payload))) throw new IOException("Baseline integrity mismatch");
            return decodePayload(payload);
        }
    }
    private static Baseline decodePayload(byte[] payload) throws IOException {
        try (DataInputStream data = new DataInputStream(new ByteArrayInputStream(payload))) {
            String schema = data.readUTF();
            if (schema.equals(CURRENT_SCHEMA)) return decodeSparse(data);
            if (!schema.equals(LEGACY_SCHEMA) && !schema.equals(OLDEST_SCHEMA)) throw new IOException("Unsupported schema");
            UUID session = UUID.fromString(data.readUTF()), world = UUID.fromString(data.readUTF());
            EventType type = EventType.parse(data.readUTF()); String map = data.readUTF();
            CuboidRegion region = new CuboidRegion(data.readUTF(), data.readDouble(), data.readDouble(), data.readDouble(), data.readDouble(), data.readDouble(), data.readDouble());
            int count = data.readInt();
            validateCoverage(region, count);
            List<Cell> cells = new ArrayList<>(count);
            Set<String> coordinates = new HashSet<>();
            for (int i = 0; i < count; i++) {
                Cell cell = readCell(data, schema, region, coordinates);
                cells.add(cell);
            }
            if (data.available() != 0) throw new IOException("Unexpected baseline data");
            return new Baseline(session, world, type, map, region, List.copyOf(cells), false);
        }
    }
    private static Baseline decodeSparse(DataInputStream data) throws IOException {
        UUID session = UUID.fromString(data.readUTF()), world = UUID.fromString(data.readUTF());
        EventType type = EventType.parse(data.readUTF()); String map = data.readUTF();
        CuboidRegion region = new CuboidRegion(data.readUTF(), data.readDouble(), data.readDouble(), data.readDouble(), data.readDouble(), data.readDouble(), data.readDouble());
        if (!integerBounds(region)) throw new IOException("Baseline coverage/bounds mismatch");
        long dx = (long) Math.floor(region.maxX()) - (long) Math.floor(region.minX()) + 1;
        long dy = (long) Math.floor(region.maxY()) - (long) Math.floor(region.minY()) + 1;
        long dz = (long) Math.floor(region.maxZ()) - (long) Math.floor(region.minZ()) + 1;
        if (dx < 1 || dy < 1 || dz < 1 || !withinScanVolume(dx, dy, dz)) throw new IOException("Baseline coverage/bounds mismatch");
        Geometry geometry = Geometry.of(region);
        int paletteSize = data.readInt();
        if (paletteSize < 1 || paletteSize > MAX_STORED_CELLS) throw new IOException("Invalid palette size");
        List<String> palette = new ArrayList<>(paletteSize);
        for (int i = 0; i < paletteSize; i++) palette.add(data.readUTF());
        int count = data.readInt();
        if (count < 0 || count > MAX_STORED_CELLS) throw new IOException("Invalid block count");
        List<Cell> cells = new ArrayList<>(count);
        int previous = -1;
        for (int i = 0; i < count; i++) {
            int delta = readVarInt(data);
            int paletteIndex = readVarInt(data);
            long index = (long) previous + delta + 1;
            if (delta < 0 || paletteIndex < 0 || paletteIndex >= paletteSize || index >= geometry.volume()) throw new IOException("Invalid sparse cell");
            previous = (int) index;
            cells.add(new Cell(geometry.xOf(previous), geometry.yOf(previous), geometry.zOf(previous), palette.get(paletteIndex), ""));
        }
        int tileCount = data.readInt();
        if (tileCount < 0 || tileCount > count) throw new IOException("Invalid tile count");
        int lastOrdinal = -1;
        for (int i = 0; i < tileCount; i++) {
            int ordinal = readVarInt(data);
            int length = data.readInt();
            if (ordinal <= lastOrdinal || ordinal >= count || length < 1 || length > 2 * 1024 * 1024 || length > data.available()) throw new IOException("Invalid tile payload");
            lastOrdinal = ordinal;
            Cell old = cells.get(ordinal);
            cells.set(ordinal, new Cell(old.x(), old.y(), old.z(), old.data(), new String(data.readNBytes(length), java.nio.charset.StandardCharsets.UTF_8)));
        }
        if (data.available() != 0) throw new IOException("Unexpected baseline data");
        return new Baseline(session, world, type, map, region, List.copyOf(cells), true);
    }
    private static void validateCoverage(CuboidRegion region, int count) throws IOException {
        if (count < 1 || count > MAX_LEGACY_CELLS) throw new IOException("Invalid block count");
        double volume = (region.maxX() - region.minX() + 1) * (region.maxY() - region.minY() + 1) * (region.maxZ() - region.minZ() + 1);
        if (!integerBounds(region) || volume != count) throw new IOException("Baseline coverage/bounds mismatch");
    }
    private static Cell readCell(DataInputStream data, String schema, CuboidRegion region, Set<String> coordinates) throws IOException {
                    int x = data.readInt(), y = data.readInt(), z = data.readInt(); String blockData = data.readUTF();
                    int tileLength = schema.equals(LEGACY_SCHEMA) ? data.readInt() : 0;
                    if (tileLength < 0 || tileLength > 2 * 1024 * 1024 || tileLength > data.available()) throw new IOException("Invalid tile payload size");
                    Cell cell = new Cell(x, y, z, blockData, new String(data.readNBytes(tileLength), java.nio.charset.StandardCharsets.UTF_8));
                    if (!insideCell(region, cell) || !coordinates.add(cell.x() + ":" + cell.y() + ":" + cell.z()))
                        throw new IOException("Invalid/duplicate baseline cell");
                    return cell;
    }
    private static boolean insideCell(CuboidRegion region, Cell cell) {
        return cell.x() >= region.minX() && cell.x() <= region.maxX() && cell.y() >= region.minY() && cell.y() <= region.maxY()
                && cell.z() >= region.minZ() && cell.z() <= region.maxZ();
    }
    private record Cell(int x, int y, int z, String data, String tile) { }
    private static boolean integerBounds(CuboidRegion r) {
        for (double value : new double[]{r.minX(), r.minY(), r.minZ(), r.maxX(), r.maxY(), r.maxZ()}) {
            if (!Double.isFinite(value) || value != Math.floor(value) || Math.abs(value) > 30_000_000) return false;
        }
        return r.minX() <= r.maxX() && r.minY() <= r.maxY() && r.minZ() <= r.maxZ();
    }
    private record Baseline(UUID session, UUID world, EventType type, String map, CuboidRegion region, List<Cell> cells, boolean sparse) { }
}
