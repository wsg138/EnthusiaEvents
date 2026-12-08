package org.enthusia.events.setup;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.enthusia.events.EnthusiaEventsPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * D-A1: setup marker blocks are real world edits, so their originals are
 * persisted at mark time and survive disconnects and crashes.
 */
class SetupMarkerTrackerTest {

    private static final String BED_DATA = "minecraft:red_bed[facing=north,occupied=false,part=foot]";

    @TempDir
    private Path dataFolder;

    private EnthusiaEventsPlugin plugin;
    private World world;
    private Block block;
    private BlockData bedData;
    private Location location;

    @BeforeEach
    void setUp() {
        plugin = mock(EnthusiaEventsPlugin.class);
        when(plugin.getDataFolder()).thenReturn(dataFolder.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getLogger("marker-tracker-test"));
        world = mock(World.class);
        when(world.getName()).thenReturn("Events-Bedwars");
        when(world.getUID()).thenReturn(UUID.randomUUID());
        bedData = mock(BlockData.class);
        when(bedData.clone()).thenReturn(bedData);
        when(bedData.getAsString()).thenReturn(BED_DATA);
        location = new Location(world, 266, 49, -87);
        block = mock(Block.class);
        when(block.getLocation()).thenReturn(location);
        when(block.getBlockData()).thenReturn(bedData);
        when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenReturn(block);
        when(world.getBlockAt(org.mockito.ArgumentMatchers.any(Location.class))).thenReturn(block);
    }

    @Test
    void markPersistsOriginalAtMarkTime() {
        SetupMarkerTracker tracker = new SetupMarkerTracker(plugin);

        tracker.mark(block, Material.BEACON, 75);

        verify(block).setType(Material.BEACON, false);
        assertEquals(1, tracker.persistedCount());
        // The persisted copy is readable from disk by a fresh store: the
        // original no longer lives only in this process's memory.
        var loaded = new SetupMarkerStore(plugin).load();
        assertEquals(1, loaded.size());
        assertEquals(BED_DATA, loaded.values().iterator().next().blockData());
        assertTrue(Files.exists(dataFolder.resolve("setup-markers.yml")));
    }

    @Test
    void crashThenStartupReconciliationRestoresOriginals() {
        SetupMarkerTracker tracker = new SetupMarkerTracker(plugin);
        tracker.mark(block, Material.BEACON, 75);
        // Simulated crash: no revert call, the tracker is simply dropped.

        BlockData restoredData = mock(BlockData.class);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld(anyString())).thenReturn(world);
            bukkit.when(() -> Bukkit.createBlockData(anyString())).thenReturn(restoredData);

            SetupMarkerTracker restarted = new SetupMarkerTracker(plugin);
            int reverted = restarted.reconcilePersisted();

            assertEquals(1, reverted);
            verify(block).setBlockData(restoredData, false);
            assertEquals(0, restarted.persistedCount());
            assertTrue(new SetupMarkerStore(plugin).load().isEmpty(),
                    "reconciled markers must be cleared from disk");
        }
    }

    @Test
    void revertRestoresOriginalAndClearsPersistence() {
        SetupMarkerTracker tracker = new SetupMarkerTracker(plugin);
        tracker.mark(block, Material.BEACON, 75);

        assertTrue(tracker.revert(location));

        verify(block).setBlockData(bedData, false);
        assertEquals(0, tracker.persistedCount());
        assertTrue(new SetupMarkerStore(plugin).load().isEmpty());
    }

    @Test
    void higherPriorityMarkerWinsAndFirstOriginalIsKept() {
        SetupMarkerTracker tracker = new SetupMarkerTracker(plugin);
        tracker.mark(block, Material.DIAMOND_BLOCK, 100);

        // A lower-priority mark on the same block must not replace the
        // marker or overwrite the saved original with the marker itself.
        tracker.mark(block, Material.LIME_WOOL, 10);

        verify(block, times(1)).setType(Material.DIAMOND_BLOCK, false);
        assertEquals(1, tracker.persistedCount());
        assertTrue(tracker.revert(location));
        verify(block).setBlockData(bedData, false);
    }
}
