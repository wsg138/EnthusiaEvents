package org.enthusia.events.reset;

import org.bukkit.Location;
import org.bukkit.World;
import org.enthusia.events.event.EventType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SessionBlockTrackerTest {

    private Location location(String worldName, int x, int y, int z) {
        World world = mock(World.class);
        when(world.getName()).thenReturn(worldName);
        Location location = mock(Location.class);
        when(location.getWorld()).thenReturn(world);
        when(location.getBlockX()).thenReturn(x);
        when(location.getBlockY()).thenReturn(y);
        when(location.getBlockZ()).thenReturn(z);
        return location;
    }

    @Test
    void keyUsesLowercaseWorldAndBlockCoordinates() {
        assertEquals("events-fight:10:64:-3", SessionBlockTracker.key("Events-Fight", 10, 64, -3));
        assertEquals(SessionBlockTracker.key("world", 1, 2, 3),
                SessionBlockTracker.key(location("World", 1, 2, 3)));
    }

    @Test
    void allowlistCoversKitCombatTypesButNotBlockEditingTypes() {
        assertTrue(SessionBlockTracker.isAllowlistEventType(EventType.FIGHT_1V1));
        assertTrue(SessionBlockTracker.isAllowlistEventType(EventType.FIGHT_FFA));
        assertTrue(SessionBlockTracker.isAllowlistEventType(EventType.SUMO_1V1));
        assertTrue(SessionBlockTracker.isAllowlistEventType(EventType.KNOCKBACK_FFA));
        assertTrue(SessionBlockTracker.isAllowlistEventType(EventType.BLOCK_PARTY));
        assertFalse(SessionBlockTracker.isAllowlistEventType(EventType.SKYWARS));
        assertFalse(SessionBlockTracker.isAllowlistEventType(EventType.BEDWARS));
        assertFalse(SessionBlockTracker.isAllowlistEventType(EventType.SPLEEF));
        assertFalse(SessionBlockTracker.isAllowlistEventType(EventType.SPLEGG));
        assertFalse(SessionBlockTracker.isAllowlistEventType(EventType.SPEEDBUILDERS));
    }

    @Test
    void placedCobwebIsTrackedUntilUntracked() {
        SessionBlockTracker tracker = new SessionBlockTracker();
        Location placed = location("arena", 5, 70, 5);
        assertFalse(tracker.isPlacedCobweb(placed));

        tracker.trackCobweb(placed);
        assertTrue(tracker.isPlacedCobweb(location("arena", 5, 70, 5)));
        assertFalse(tracker.isPlacedCobweb(location("arena", 6, 70, 5)));
        assertFalse(tracker.isPlacedCobweb(location("other", 5, 70, 5)));
        assertFalse(tracker.isPlacedWater(placed));

        tracker.untrackCobweb(placed);
        assertFalse(tracker.isPlacedCobweb(placed));
    }

    @Test
    void placedWaterIsTrackedSeparatelyFromCobwebs() {
        SessionBlockTracker tracker = new SessionBlockTracker();
        Location poured = location("arena", 1, 64, 1);
        tracker.trackWater(poured);
        assertTrue(tracker.isPlacedWater(location("arena", 1, 64, 1)));
        assertFalse(tracker.isPlacedCobweb(poured));
        assertEquals(1, tracker.trackedBlocks());
    }

    @Test
    void clearDropsEveryTrackedBlock() {
        SessionBlockTracker tracker = new SessionBlockTracker();
        tracker.trackCobweb(location("arena", 1, 2, 3));
        tracker.trackWater(location("arena", 4, 5, 6));
        assertEquals(2, tracker.trackedBlocks());

        tracker.clear();
        assertEquals(0, tracker.trackedBlocks());
        assertFalse(tracker.isPlacedCobweb(location("arena", 1, 2, 3)));
        assertFalse(tracker.isPlacedWater(location("arena", 4, 5, 6)));
    }
}
