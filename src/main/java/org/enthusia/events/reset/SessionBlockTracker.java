package org.enthusia.events.reset;

import org.bukkit.Location;
import org.enthusia.events.event.EventType;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Tracks the blocks a live event session is responsible for: cobwebs a
 * participant placed and water a participant poured (including where that
 * water flowed). ArenaResetService remembers the pre-change state of every
 * tracked block, so a session can never leave the arena altered, and the
 * restriction listeners use the tracker to tell session blocks apart from
 * arena blocks that were there before the event.
 *
 * The allowlist built on this tracker is deliberately narrow: it covers the
 * event types whose participants may not edit blocks at all today. Types
 * with their own block-editing rules (SkyWars, BedWars, Spleef, Splegg,
 * Speedbuilders) keep those rules untouched.
 */
public final class SessionBlockTracker {

    private final Set<String> placedCobwebs = new HashSet<>();
    private final Set<String> placedWater = new HashSet<>();

    /** Event types where the session placement allowlist applies. */
    public static boolean isAllowlistEventType(EventType type) {
        return type != EventType.SKYWARS
                && type != EventType.BEDWARS
                && type != EventType.SPLEEF
                && type != EventType.SPLEGG
                && type != EventType.SPEEDBUILDERS;
    }

    public static String key(String worldName, int x, int y, int z) {
        return worldName.toLowerCase(Locale.ROOT) + ":" + x + ":" + y + ":" + z;
    }

    public static String key(Location location) {
        return key(location.getWorld().getName(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
    }

    public void trackCobweb(Location location) {
        placedCobwebs.add(key(location));
    }

    public void untrackCobweb(Location location) {
        placedCobwebs.remove(key(location));
    }

    public boolean isPlacedCobweb(Location location) {
        return placedCobwebs.contains(key(location));
    }

    public void trackWater(Location location) {
        placedWater.add(key(location));
    }

    public boolean isPlacedWater(Location location) {
        return placedWater.contains(key(location));
    }

    public int trackedBlocks() {
        return placedCobwebs.size() + placedWater.size();
    }

    public void clear() {
        placedCobwebs.clear();
        placedWater.clear();
    }
}
