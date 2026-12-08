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
     * Marks a block: remembers (and persists) its original state the first
     * time it is marked, then replaces it with the marker material. A
     * higher-priority marker already in place wins, exactly as the wizard's
     * in-memory version behaved.
     */
    public void mark(Block block, Material material, int priority) {
        String key = blockKey(block.getLocation());
        MarkerState current = markerStates.get(key);
        if (current != null && current.priority() > priority) {
            return;
        }
        capture(block.getLocation(), block.getBlockData().clone());
        markerStates.put(key, new MarkerState(priority, material));
        block.setType(material, false);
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

    /** Restores the block at a location to its pre-marker state, if it was marked. */
    public boolean revert(Location location) {
        if (location == null || location.getWorld() == null) {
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
     * Reverts every marker still persisted on disk and clears the in-memory
     * state. Used at startup (leftovers belong to setup sessions that died
     * with the previous run) and on plugin disable. Markers whose world is
     * not loaded stay persisted so a later startup can still revert them.
     *
     * @return how many blocks were restored
     */
    public int reconcilePersisted() {
        int reverted = 0;
        for (SetupMarkerStore.PersistedMarker marker : new ArrayList<>(persisted.values())) {
            World world = Bukkit.getWorld(marker.worldName());
            if (world == null) {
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
            reverted++;
        }
        if (reverted > 0) {
            store.save(persisted);
        }
        originalBlocks.clear();
        markerStates.clear();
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
