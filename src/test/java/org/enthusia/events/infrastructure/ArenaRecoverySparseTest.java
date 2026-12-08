package org.enthusia.events.infrastructure;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.enthusia.events.EnthusiaEventsPlugin;
import org.enthusia.events.event.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
/** Sparse EE-ARENA-4 capture/restore, the legacy dense path, and the limit migration. */
class ArenaRecoverySparseTest {
    private static final String WORLD_NAME = "world";
    private static final String STONE = "minecraft:stone";
    private static final String DIRT = "minecraft:dirt";
    private static final String AIR = "minecraft:air";
    @TempDir Path root;
    private EnthusiaEventsPlugin plugin; private YamlConfiguration config;
    private World world; private Chunk chunk; private EventMap map; private EventSession session;
    /** Live block state per "x,y,z"; absent means air. */
    private final Map<String, String> blocks = new HashMap<>();
    private final Map<String, Block> blockMocks = new HashMap<>();
    private record Step(Runnable action, AtomicBoolean cancelled) { }
    private final List<Step> steps = new ArrayList<>();
    /** Runs scheduled timer work until every task has cancelled itself. */
    private void drain() {
        for (int round = 0; round < 200; round++) {
            var live = steps.stream().filter(step -> !step.cancelled().get()).toList();
            if (live.isEmpty()) return;
            live.forEach(step -> step.action().run());
        }
        fail("scheduled work did not settle");
    }

    @BeforeEach void setup() {
        plugin = mock(EnthusiaEventsPlugin.class); config = new YamlConfiguration();
        var scheduler = mock(BukkitScheduler.class);
        var server = mock(Server.class); world = mock(World.class); chunk = mock(Chunk.class);
        config.set("recovery.arena.enabled", true);
        config.set("recovery.arena.max-blocks", 1_000_000);
        config.set("recovery.arena.blocks-per-tick", 32_768);
        when(plugin.getConfig()).thenReturn(config); when(plugin.getDataFolder()).thenReturn(root.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger()); when(plugin.getServer()).thenReturn(server);
        when(server.getScheduler()).thenReturn(scheduler);
        UUID worldId = UUID.randomUUID();
        when(server.getWorld(any(UUID.class))).thenReturn(world); when(server.getWorld(WORLD_NAME)).thenReturn(world);
        when(server.createBlockData(anyString())).thenAnswer(call -> blockData(call.getArgument(0)));
        when(world.getUID()).thenReturn(worldId); when(world.getName()).thenReturn(WORLD_NAME);
        when(world.getMinHeight()).thenReturn(0); when(world.getMaxHeight()).thenReturn(128);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        when(world.getChunkAt(anyInt(), anyInt())).thenReturn(chunk);
        when(world.getChunkAtAsync(anyInt(), anyInt(), anyBoolean())).thenReturn(CompletableFuture.completedFuture(chunk));
        when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenAnswer(call ->
                block(call.getArgument(0), call.getArgument(1), call.getArgument(2)));
        map = new EventMap(EventType.RUNNER, "arena"); map.worldName(WORLD_NAME);
        map.region(new CuboidRegion(WORLD_NAME, 0, 64, 0, 3, 65, 3)); // 4x2x4 = 32 cells
        var maps = mock(MapSetupService.class);
        when(maps.find(EventType.RUNNER, "arena")).thenReturn(Optional.of(map));
        when(plugin.maps()).thenReturn(maps);
        session = new EventSession(new EventDefinition(EventType.RUNNER, "Test", Material.STICK, "", false, false, false), EventPhase.PRESTART);
        session.selectedMap(map);
        when(scheduler.runTaskTimer(eq(plugin), any(Runnable.class), anyLong(), anyLong())).thenAnswer(call -> {
            BukkitTask handle = mock(BukkitTask.class);
            var cancelled = new AtomicBoolean();
            doAnswer(cancel -> { cancelled.set(true); return null; }).when(handle).cancel();
            steps.add(new Step(call.getArgument(1), cancelled));
            return handle;
        });
        when(scheduler.runTaskAsynchronously(eq(plugin), any(Runnable.class))).thenAnswer(call -> { ((Runnable) call.getArgument(1)).run(); return mock(BukkitTask.class); });
        when(scheduler.runTask(eq(plugin), any(Runnable.class))).thenAnswer(call -> { ((Runnable) call.getArgument(1)).run(); return mock(BukkitTask.class); });
    }
    private org.bukkit.block.data.BlockData blockData(String text) {
        var data = mock(org.bukkit.block.data.BlockData.class); when(data.getAsString()).thenReturn(text);
        when(data.getMaterial()).thenReturn(materialOf(text)); return data;
    }
    private Material materialOf(String text) {
        if (text.equals(STONE)) return Material.STONE;
        if (text.equals(DIRT)) return Material.DIRT;
        return Material.AIR;
    }
    private Block block(int x, int y, int z) {
        String key = x + "," + y + "," + z;
        return blockMocks.computeIfAbsent(key, ignored -> {
            Block block = mock(Block.class);
            when(block.getX()).thenReturn(x); when(block.getY()).thenReturn(y); when(block.getZ()).thenReturn(z);
            when(block.getWorld()).thenReturn(world);
            when(block.getType()).thenAnswer(call -> materialOf(blocks.getOrDefault(key, AIR)));
            when(block.getBlockData()).thenAnswer(call -> blockData(blocks.getOrDefault(key, AIR)));
            doAnswer(call -> { blocks.put(key, ((org.bukkit.block.data.BlockData) call.getArgument(0)).getAsString()); return null; })
                    .when(block).setBlockData(any(org.bukkit.block.data.BlockData.class), anyBoolean());
            var state = mock(org.bukkit.block.BlockState.class); when(block.getState()).thenReturn(state);
            return block;
        });
    }
    private void set(int x, int y, int z, String data) { blocks.put(x + "," + y + "," + z, data); }
    private String get(int x, int y, int z) { return blocks.getOrDefault(x + "," + y + "," + z, AIR); }

    @Test void sparseCaptureStoresOnlyNonAirAndRestoreUndoesPlacedAndChanged() {
        set(0, 64, 0, STONE); set(1, 64, 1, DIRT); // 2 non-air cells of 32
        var recovery = new ArenaRecovery(plugin);
        var ready = new boolean[1];
        recovery.prepare(session, () -> ready[0] = true, failure -> fail(failure)); drain();
        assertTrue(ready[0]);
        assertTrue(recovery.prepared(session));
        // Session damage: change a captured cell, break one, place into air.
        set(0, 64, 0, DIRT); blocks.remove("1,64,1"); set(3, 65, 3, STONE);
        recovery.retry(); drain();
        assertEquals(STONE, get(0, 64, 0));
        assertEquals(DIRT, get(1, 64, 1));
        assertEquals(AIR, get(3, 65, 3), "block placed into previously-air cell must be removed");
        assertFalse(recovery.blocked());
    }
    @Test void storedLimitFailurePublishesNothing() {
        set(0, 64, 0, STONE); set(1, 64, 1, DIRT);
        config.set("recovery.arena.max-blocks", 1);
        var recovery = new ArenaRecovery(plugin);
        var failures = new ArrayList<String>();
        recovery.prepare(session, () -> fail("should not prepare"), failures::add); drain();
        assertEquals(1, failures.size());
        assertTrue(failures.getFirst().contains("non-air blocks"), failures.getFirst());
        assertFalse(Files.exists(root.resolve("recovery/arena/pending.bin")));
    }
    @Test void regionOverScanVolumeIsRefusedWithoutCapture() {
        map.region(new CuboidRegion(WORLD_NAME, 0, 0, 0, 500, 300, 700)); // ~105M cells
        var recovery = new ArenaRecovery(plugin);
        var failures = new ArrayList<String>();
        recovery.prepare(session, () -> fail("should not prepare"), failures::add); drain();
        assertEquals(1, failures.size());
        assertTrue(failures.getFirst().contains("too large to scan"), failures.getFirst());
    }
    @Test void legacyDenseBaselineStillRestores() throws Exception {
        // Hand-encode an EE-ARENA-3 baseline for a one-cell region holding stone.
        map.region(new CuboidRegion(WORLD_NAME, 0, 64, 0, 0, 64, 0));
        set(0, 64, 0, STONE);
        Path pending = root.resolve("recovery/arena/pending.bin"); Files.createDirectories(pending.getParent());
        ByteArrayOutputStream payload = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(payload)) {
            out.writeUTF("EE-ARENA-3"); out.writeUTF(session.id().toString()); out.writeUTF(world.getUID().toString());
            out.writeUTF("RUNNER"); out.writeUTF("arena"); out.writeUTF(WORLD_NAME);
            out.writeDouble(0); out.writeDouble(64); out.writeDouble(0); out.writeDouble(0); out.writeDouble(64); out.writeDouble(0);
            out.writeInt(1); out.writeInt(0); out.writeInt(64); out.writeInt(0); out.writeUTF(STONE); out.writeInt(0);
        }
        byte[] bytes = payload.toByteArray();
        ByteArrayOutputStream envelope = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(envelope)) {
            out.writeUTF(PlayerSnapshotArchive.digest(bytes)); out.writeInt(bytes.length); out.write(bytes);
        }
        Files.write(pending, envelope.toByteArray());
        blocks.remove("0,64,0"); // the cell was broken after the crash
        var recovery = new ArenaRecovery(plugin);
        assertTrue(recovery.blocked());
        recovery.retry(); drain();
        assertEquals(STONE, get(0, 64, 0));
        assertFalse(recovery.blocked());
    }
    @Test void limitMigrationOnlyTouchesShippedDefaults() {
        var fresh = new YamlConfiguration();
        assertEquals(1_000_000, ArenaRecovery.storedBlockLimit(fresh)); // unset -> new default
        fresh.set("recovery.arena.max-blocks", 20_000);
        assertEquals(1_000_000, ArenaRecovery.storedBlockLimit(fresh), "shipped old default migrates");
        fresh.set("recovery.arena.max-blocks", 123_456);
        assertEquals(123_456, ArenaRecovery.storedBlockLimit(fresh), "staff-set value is respected");
        fresh.set("recovery.arena.max-blocks", 99_000_000);
        assertEquals(2_000_000, ArenaRecovery.storedBlockLimit(fresh), "hard clamp still applies");
        var ticks = new YamlConfiguration();
        assertEquals(8_192, ArenaRecovery.blocksPerTick(ticks));
        ticks.set("recovery.arena.blocks-per-tick", 128);
        assertEquals(8_192, ArenaRecovery.blocksPerTick(ticks), "shipped old default migrates");
        ticks.set("recovery.arena.blocks-per-tick", 256);
        assertEquals(256, ArenaRecovery.blocksPerTick(ticks), "staff-set value is respected");
    }
}
