package org.enthusia.events.setup;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.enthusia.events.EnthusiaEventsPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/**
 * Owns the setup wizard's marker blocks and their original states (D-A1).
 * Every original captured here is written through to {@link
 * SetupMarkerStore} in the same call, so the in-memory map is only a cache:
 * a crash, a staff disconnect or a plugin disable can never strand a
 * marker in the world — quit/disable revert through this tracker, and
 * anything still persisted at startup is reverted by {@link
 * #reconcilePersisted()}.
 */
public final class SetupMarkerTracker {

    private final EnthusiaEventsPlugin plugin;
    private final SetupMarkerStore store;
    private final Map<String, BlockData> originalBlocks = new HashMap<>();
    private final Map<String, MarkerState> markerStates = new HashMap<>();
    private final Map<String, SetupMarkerStore.PersistedMarker> persisted;

    public SetupMarkerTracker(EnthusiaEventsPlugin plugin) {
        this.plugin = plugin;
        this.store = new SetupMarkerStore(plugin);
        this.persisted = store.load();
    }

    /**
     * Whether the chunk holding a location is already loaded. Every block
     * read or write in the setup flow must check this first: touching a
     * block in an unloaded chunk loads that chunk synchronously on the
     * main thread, and a cold chunk that still needs a version upgrade
     * can wedge the whole server that way (defect F-T2, the same
     * mechanism as D1). Callers either apply their edit only when this
     * is true or defer it through an async chunk load.
     */
    public static boolean chunkLoaded(Location location) {
        return location != null && location.getWorld() != null
                && location.getWorld().isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4);
    }

    /** Whether the chunk holding the given block coordinates is already loaded. */
    public static boolean chunkLoaded(World world, int blockX, int blockZ) {
        return world != null && world.isChunkLoaded(blockX >> 4, blockZ >> 4);
    }

    /**
     * Marks a block: remembers (and persists) its original state the first
     * time it is marked, then replaces it with the marker material. A
     * higher-priority marker already in place wins, exactly as the wizard's
     * in-memory version behaved.
     *
     * @return false when the block's chunk is not loaded: the block is not
     *         touched at all (reading its original would synchronously
     *         load the chunk), so the caller can defer or skip the mark
     */
    public boolean mark(Block block, Material material, int priority) {
        if (!chunkLoaded(block.getLocation())) {
            return false;
        }
        String key = blockKey(block.getLocation());
        MarkerState current = markerStates.get(key);
        if (current != null && current.priority() > priority) {
            return true;
        }
        capture(block.getLocation(), block.getBlockData().clone());
        markerStates.put(key, new MarkerState(priority, material));
        block.setType(material, false);
        return true;
    }

    /**
     * Marks the block at a location, resolving the block only when its
     * chunk is already loaded.
     *
     * @return false when the chunk is not loaded and nothing was touched
     */
    public boolean mark(Location location, Material material, int priority) {
        if (!chunkLoaded(location)) {
            return false;
        }
        return mark(location.getBlock(), material, priority);
    }

    /**
     * Records the original state of a block whose replacement the caller
     * performs itself (the Elytra checkpoint-block placement path, where
     * the placed gold block comes from a BlockPlaceEvent).
     */
    public void captureOriginal(Location location, BlockData original, int priority, Material material) {
        if (location == null || location.getWorld() == null || original == null) {
            return;
        }
        capture(location, original.clone());
        markerStates.put(blockKey(location), new MarkerState(priority, material));
    }

    private void capture(Location location, BlockData original) {
        String key = blockKey(location);
        if (originalBlocks.putIfAbsent(key, original) != null) {
            return;
        }
        SetupMarkerStore.PersistedMarker marker = new SetupMarkerStore.PersistedMarker(
                location.getWorld().getName(),
                location.getBlockX(), location.getBlockY(), location.getBlockZ(),
                original.getAsString());
        if (persisted.putIfAbsent(marker.key(), marker) == null) {
            store.save(persisted);
        }
    }

    /**
     * Removes and returns the original state saved for a location, dropping
     * its persisted entry. Returns null when the location was never marked.
     * The caller decides whether to write the original back to the world.
     */
    public BlockData takeOriginal(Location location) {
        if (location == null || location.getWorld() == null) {
            return null;
        }
        String key = blockKey(location);
        BlockData original = originalBlocks.remove(key);
        markerStates.remove(key);
        String persistedKey = SetupMarkerStore.PersistedMarker.key(location.getWorld().getName(),
                location.getBlockX(), location.getBlockY(), location.getBlockZ());
        if (persisted.remove(persistedKey) != null) {
            store.save(persisted);
        }
        return original;
    }

    /**
     * Restores the block at a location to its pre-marker state, if it was marked.
     * When the chunk has unloaded since the mark, the revert is skipped and
     * the original is KEPT, in memory and in the persisted store: writing it
     * back would synchronously load the chunk (F-T2), and the persisted
     * entry is the safety net — {@link #reconcilePersisted()} restores it at
     * the next startup (or a later revert once the chunk is loaded again).
     */
    public boolean revert(Location location) {
        if (location == null || location.getWorld() == null) {
            return false;
        }
        if (!originalBlocks.containsKey(blockKey(location))) {
            return false;
        }
        if (!chunkLoaded(location)) {
            return false;
        }
        BlockData original = takeOriginal(location);
        if (original == null) {
            return false;
        }
        location.getBlock().setBlockData(original, false);
        return true;
    }

    /**
     * Reverts every marker still persisted on disk whose chunk is already
     * loaded, and drops its in-memory state. Used at startup (leftovers
     * belong to setup sessions that died with the previous run) and on
     * plugin disable. Markers whose world is not loaded, or whose chunk
     * is not loaded, stay persisted so a later startup can still revert
     * them: touching their blocks here would synchronously load cold
     * chunks on the main thread (F-T2).
     *
     * @return how many blocks were restored
     */
    public int reconcilePersisted() {
        int reverted = 0;
        for (SetupMarkerStore.PersistedMarker marker : new ArrayList<>(persisted.values())) {
            World world = Bukkit.getWorld(marker.worldName());
            if (world == null || !chunkLoaded(world, marker.x(), marker.z())) {
                continue;
            }
            BlockData original;
            try {
                original = Bukkit.createBlockData(marker.blockData());
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("Could not parse persisted setup marker data '"
                        + marker.blockData() + "'; leaving it for manual repair.");
                continue;
            }
            world.getBlockAt(marker.x(), marker.y(), marker.z()).setBlockData(original, false);
            persisted.remove(marker.key());
            Location location = new Location(world, marker.x(), marker.y(), marker.z());
            originalBlocks.remove(blockKey(location));
            markerStates.remove(blockKey(location));
            reverted++;
        }
        if (reverted > 0) {
            store.save(persisted);
        }
        return reverted;
    }

    /** How many originals are currently held (in memory and on disk combined view for tests). */
    public int trackedCount() {
        return originalBlocks.size();
    }

    public int persistedCount() {
        return persisted.size();
    }

    private static String blockKey(Location location) {
        return location.getWorld().getUID() + ":" + location.getBlockX() + ":" + location.getBlockY() + ":" + location.getBlockZ();
    }

    private record MarkerState(int priority, Material material) {
    }
}
