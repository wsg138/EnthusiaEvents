package org.enthusia.events.util;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

/**
 * Location storage. Map setup data (maps.yml, snapshots) keeps the compact
 * comma-serialised string form. Config.yml locations (hub, trophy room,
 * podium, regions) use a small YAML map instead — world/x/y/z/yaw/pitch —
 * because staff hand-edit those, and a 17-digit float string is one
 * transposed digit away from a hub in the void (audit H2). Readers accept
 * both forms, and {@link #migrateConfigLocations} rewrites legacy strings
 * to maps on boot so existing installs heal themselves.
 */
public final class LocationCodec {

    /** Config paths whose values are single locations (rotation kept). */
    private static final List<String> CONFIG_POINT_PATHS = List.of(
            "locations.waiting-hub",
            "locations.trophy-room",
            "locations.podium.first",
            "locations.podium.second",
            "locations.podium.third"
    );

    /** Config paths whose values are region corners (rotation dropped). */
    private static final List<String> CONFIG_CORNER_PATHS = List.of(
            "locations.waiting-hub-region.pos1",
            "locations.waiting-hub-region.pos2",
            "locations.trophy-room-region.pos1",
            "locations.trophy-room-region.pos2"
    );

    private LocationCodec() {
    }

    public static String encode(Location location) {
        if (location == null || location.getWorld() == null) {
            return "";
        }
        return location.getWorld().getName() + "," + location.getX() + "," + location.getY() + "," + location.getZ()
                + "," + location.getYaw() + "," + location.getPitch();
    }

    public static Location decode(String raw) {
        RawLocation parsed = parse(raw);
        if (parsed == null) {
            return null;
        }
        World world = resolveWorld(parsed.world());
        if (world == null) {
            return null;
        }
        return new Location(world, parsed.x(), parsed.y(), parsed.z(), parsed.yaw(), parsed.pitch());
    }

    /**
     * Read a config location stored either as a YAML map section or as a
     * legacy comma-serialised string. Returns null when unset or invalid.
     */
    public static Location decodeConfig(FileConfiguration config, String path) {
        ConfigurationSection section = config.getConfigurationSection(path);
        if (section != null) {
            return readSection(section);
        }
        return decode(config.getString(path, ""));
    }

    /** Store a location in config as a YAML map, replacing any legacy string. */
    public static void writeConfig(FileConfiguration config, String path, Location location, boolean includeRotation) {
        config.set(path, null);
        if (location == null || location.getWorld() == null) {
            config.set(path, "");
            return;
        }
        ConfigurationSection section = config.createSection(path);
        writeSection(section, new RawLocation(location.getWorld().getName(),
                location.getX(), location.getY(), location.getZ(),
                location.getYaw(), location.getPitch()), includeRotation);
    }

    /**
     * Rewrite every legacy string location in config.yml to the YAML map
     * form. Returns how many values were migrated. Values that are already
     * sections, blank, or unparseable are left exactly as they are.
     */
    public static int migrateConfigLocations(FileConfiguration config) {
        int migrated = 0;
        for (String path : CONFIG_POINT_PATHS) {
            migrated += migrateOne(config, path, true) ? 1 : 0;
        }
        for (String path : CONFIG_CORNER_PATHS) {
            migrated += migrateOne(config, path, false) ? 1 : 0;
        }
        return migrated;
    }

    private static boolean migrateOne(FileConfiguration config, String path, boolean includeRotation) {
        if (config.isConfigurationSection(path)) {
            return false;
        }
        RawLocation parsed = parse(config.getString(path, ""));
        if (parsed == null) {
            return false;
        }
        config.set(path, null);
        writeSection(config.createSection(path), parsed, includeRotation);
        return true;
    }

    private static Location readSection(ConfigurationSection section) {
        String worldName = section.getString("world", "");
        if (worldName == null || worldName.isBlank()) {
            return null;
        }
        World world = resolveWorld(worldName);
        if (world == null) {
            return null;
        }
        return new Location(
                world,
                section.getDouble("x", 0.0D),
                section.getDouble("y", 0.0D),
                section.getDouble("z", 0.0D),
                (float) section.getDouble("yaw", 0.0D),
                (float) section.getDouble("pitch", 0.0D)
        );
    }

    private static void writeSection(ConfigurationSection section, RawLocation location, boolean includeRotation) {
        section.set("world", location.world());
        section.set("x", round(location.x(), 3));
        section.set("y", round(location.y(), 3));
        section.set("z", round(location.z(), 3));
        if (includeRotation) {
            section.set("yaw", round(location.yaw(), 2));
            section.set("pitch", round(location.pitch(), 2));
        }
    }

    private static World resolveWorld(String name) {
        World world = Bukkit.getWorld(name);
        if (world == null) {
            world = Bukkit.createWorld(new WorldCreator(name));
        }
        return world;
    }

    private static double round(double value, int decimals) {
        double factor = Math.pow(10, decimals);
        return Math.round(value * factor) / factor;
    }

    /** A parsed legacy string location, before any world is resolved. */
    public record RawLocation(String world, double x, double y, double z, float yaw, float pitch) {
    }

    /** Parse the legacy comma form; null when the value is blank or malformed. */
    public static RawLocation parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String[] parts = raw.split(",");
        if (parts.length < 6) {
            return null;
        }
        try {
            return new RawLocation(
                    parts[0],
                    Double.parseDouble(parts[1]),
                    Double.parseDouble(parts[2]),
                    Double.parseDouble(parts[3]),
                    Float.parseFloat(parts[4]),
                    Float.parseFloat(parts[5])
            );
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
