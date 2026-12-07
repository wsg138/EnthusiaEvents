package org.enthusia.events.util;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocationCodecTest {

    @Test
    void parsesLegacyStringForm() {
        LocationCodec.RawLocation parsed = LocationCodec.parse(
                "ee_waiting_hub,50.57498268215199,72.0,-99.50986785008155,1.4626465,-2.7649562");
        assertEquals("ee_waiting_hub", parsed.world());
        assertEquals(50.57498268215199D, parsed.x(), 0.0000001D);
        assertEquals(72.0D, parsed.y(), 0.0000001D);
        assertEquals(-99.50986785008155D, parsed.z(), 0.0000001D);
        assertEquals(1.4626465F, parsed.yaw(), 0.000001F);
        assertEquals(-2.7649562F, parsed.pitch(), 0.000001F);
    }

    @Test
    void rejectsBlankTruncatedAndNonNumericStrings() {
        assertNull(LocationCodec.parse(null));
        assertNull(LocationCodec.parse(""));
        assertNull(LocationCodec.parse("   "));
        assertNull(LocationCodec.parse("world,1,2"));
        assertNull(LocationCodec.parse("world,one,2,3,4,5"));
    }

    @Test
    void migrationRewritesPointsWithRoundedValuesAndRotation() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("locations.waiting-hub",
                "ee_waiting_hub,50.57498268215199,72.0,-99.50986785008155,1.4626465,-2.7649562");

        int migrated = LocationCodec.migrateConfigLocations(config);

        assertEquals(1, migrated);
        assertTrue(config.isConfigurationSection("locations.waiting-hub"));
        assertEquals("ee_waiting_hub", config.getString("locations.waiting-hub.world"));
        assertEquals(50.575D, config.getDouble("locations.waiting-hub.x"), 0.0000001D);
        assertEquals(72.0D, config.getDouble("locations.waiting-hub.y"), 0.0000001D);
        assertEquals(-99.51D, config.getDouble("locations.waiting-hub.z"), 0.0000001D);
        assertEquals(1.46D, config.getDouble("locations.waiting-hub.yaw"), 0.0000001D);
        assertEquals(-2.76D, config.getDouble("locations.waiting-hub.pitch"), 0.0000001D);
    }

    @Test
    void migrationDropsRotationForRegionCorners() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("locations.waiting-hub-region.pos1",
                "ee_waiting_hub,108.60076544875353,103.77693298238336,-42.453900774301374,179.45349,49.811794");

        int migrated = LocationCodec.migrateConfigLocations(config);

        assertEquals(1, migrated);
        assertEquals(108.601D, config.getDouble("locations.waiting-hub-region.pos1.x"), 0.0000001D);
        assertEquals(103.777D, config.getDouble("locations.waiting-hub-region.pos1.y"), 0.0000001D);
        assertEquals(-42.454D, config.getDouble("locations.waiting-hub-region.pos1.z"), 0.0000001D);
        assertFalse(config.contains("locations.waiting-hub-region.pos1.yaw"));
        assertFalse(config.contains("locations.waiting-hub-region.pos1.pitch"));
    }

    @Test
    void migrationLeavesSectionsBlanksAndGarbageUntouched() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("locations.trophy-room", "");
        config.set("locations.podium.first", "not-a-location");
        config.createSection("locations.podium.second");
        config.set("locations.podium.second.world", "ee_trophy_room");
        config.set("locations.podium.second.x", 1.0D);

        int migrated = LocationCodec.migrateConfigLocations(config);

        assertEquals(0, migrated);
        assertEquals("", config.getString("locations.trophy-room"));
        assertEquals("not-a-location", config.getString("locations.podium.first"));
        assertEquals("ee_trophy_room", config.getString("locations.podium.second.world"));
    }

    @Test
    void migrationIsIdempotent() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("locations.trophy-room", "ee_trophy_room,0.49790136607929325,101.0,0.19401821155330157,-179.02435,3.5386548");

        assertEquals(1, LocationCodec.migrateConfigLocations(config));
        assertEquals(0, LocationCodec.migrateConfigLocations(config));
        assertEquals(0.498D, config.getDouble("locations.trophy-room.x"), 0.0000001D);
        assertEquals(-179.02D, config.getDouble("locations.trophy-room.yaw"), 0.0000001D);
    }
}
