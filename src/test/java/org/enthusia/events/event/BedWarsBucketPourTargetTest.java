package org.enthusia.events.event;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression guard for the BedWars spawn-protection bucket check. Paper's
 * PlayerBucketEmptyEvent.getBlock() is already the cell the liquid lands in
 * (a click on a block at y=130 produced a bucket block at y=131 in the live
 * Paper 26.2 diagnostic), so the protection check must judge that cell
 * itself — applying getRelative(face) overshoots one cell past the pour.
 */
class BedWarsBucketPourTargetTest {

    private PlayerBucketEmptyEvent eventWith(Block block, BlockFace face) {
        PlayerBucketEmptyEvent event = mock(PlayerBucketEmptyEvent.class);
        when(event.getBlock()).thenReturn(block);
        when(event.getBlockFace()).thenReturn(face);
        return event;
    }

    private Block blockAt(World world, int x, int y, int z) {
        Block block = mock(Block.class);
        when(block.getLocation()).thenReturn(new Location(world, x, y, z));
        return block;
    }

    @Test
    void pourTargetIsTheBucketBlockItselfWhenFacePointsUp() {
        World world = mock(World.class);
        Block landingCell = blockAt(world, 5, 131, 4);

        Location target = EventSessionHardeningListener.bucketPourTarget(
                eventWith(landingCell, BlockFace.UP));

        assertSame(landingCell.getLocation(), target);
        assertEquals(131, target.getBlockY());
        verify(landingCell, never()).getRelative(any(BlockFace.class));
    }

    @Test
    void pourTargetNeverShiftsWithTheClickedFace() {
        World world = mock(World.class);
        for (BlockFace face : new BlockFace[]{BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
                BlockFace.EAST, BlockFace.WEST, BlockFace.SELF}) {
            Block landingCell = blockAt(world, 266, 49, -87);

            Location target = EventSessionHardeningListener.bucketPourTarget(
                    eventWith(landingCell, face));

            assertEquals(266, target.getBlockX(), "face " + face);
            assertEquals(49, target.getBlockY(), "face " + face);
            assertEquals(-87, target.getBlockZ(), "face " + face);
            verify(landingCell, never()).getRelative(any(BlockFace.class));
        }
    }
}
