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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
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
        // Warm-chunk default: the F-T2 guards only engage when this is false.
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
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
    void markInUnloadedChunkTouchesNothing() {
        // F-T2: reading the original of a cold chunk would synchronously
        // load it on the main thread, so a cold mark must be a no-op.
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(false);
        SetupMarkerTracker tracker = new SetupMarkerTracker(plugin);

        assertFalse(tracker.mark(block, Material.BEACON, 75));
        assertFalse(tracker.mark(location, Material.BEACON, 75));

        verify(block, never()).getBlockData();
        verify(block, never()).setType(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyBoolean());
        assertEquals(0, tracker.persistedCount());
        assertTrue(new SetupMarkerStore(plugin).load().isEmpty());
    }

    @Test
    void revertInUnloadedChunkKeepsPersistedOriginal() {
        // F-T2: the chunk unloaded after the mark. The revert must skip
        // the write but never lose the original: it stays persisted, and
        // a later revert with the chunk loaded restores it.
        SetupMarkerTracker tracker = new SetupMarkerTracker(plugin);
        tracker.mark(block, Material.BEACON, 75);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(false);

        assertFalse(tracker.revert(location));

        verify(block, never()).setBlockData(org.mockito.ArgumentMatchers.any(BlockData.class),
                org.mockito.ArgumentMatchers.anyBoolean());
        assertEquals(1, tracker.persistedCount());
        assertEquals(1, new SetupMarkerStore(plugin).load().size());

        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        assertTrue(tracker.revert(location));
        verify(block).setBlockData(bedData, false);
        assertEquals(0, tracker.persistedCount());
    }

    @Test
    void reconcileSkipsColdChunksAndKeepsThemPersisted() {
        // F-T2: startup reconciliation runs on the main thread, so it
        // must not touch blocks in cold chunks either; those markers
        // stay persisted for a later startup whose chunks are warm.
        SetupMarkerTracker tracker = new SetupMarkerTracker(plugin);
        tracker.mark(block, Material.BEACON, 75);
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(false);

        BlockData restoredData = mock(BlockData.class);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld(anyString())).thenReturn(world);
            bukkit.when(() -> Bukkit.createBlockData(anyString())).thenReturn(restoredData);

            SetupMarkerTracker restarted = new SetupMarkerTracker(plugin);
            assertEquals(0, restarted.reconcilePersisted());
            assertEquals(1, restarted.persistedCount());
            verify(block, never()).setBlockData(org.mockito.ArgumentMatchers.any(BlockData.class),
                    org.mockito.ArgumentMatchers.anyBoolean());

            when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
            assertEquals(1, restarted.reconcilePersisted());
            verify(block).setBlockData(restoredData, false);
            assertEquals(0, restarted.persistedCount());
        }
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
