package org.enthusia.events.setup;

import org.bukkit.configuration.file.YamlConfiguration;
import org.enthusia.events.EnthusiaEventsPlugin;
import org.enthusia.events.infrastructure.AtomicFiles;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Level;

/**
 * Disk persistence for setup-wizard marker blocks (D-A1). SetupWizard.mark()
 * replaces a real arena block with a marker block and, before this store,
 * kept the original block state only in memory — a staff disconnect or a
 * server crash mid-setup permanently destroyed the clicked block (a real
 * BedWars bed became a beacon). This mirrors the FIX-3 setup-inventory
 * snapshot pattern: every original is written through to disk at mark
 * time, removed when the marker is reverted, and any entry still present
 * at startup belongs to a setup session that no longer exists, so it is
 * reverted by {@link SetupMarkerTracker#reconcilePersisted()}.
 */
public final class SetupMarkerStore {

    private final EnthusiaEventsPlugin plugin;
    private final File file;

    public SetupMarkerStore(EnthusiaEventsPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "setup-markers.yml");
    }

    /** One marked block: where it is and the exact block data it held before the marker replaced it. */
    public record PersistedMarker(String worldName, int x, int y, int z, String blockData) {
        public String key() {
            return key(worldName, x, y, z);
        }

        public static String key(String worldName, int x, int y, int z) {
            return worldName + ":" + x + ":" + y + ":" + z;
        }
    }

    public Map<String, PersistedMarker> load() {
        Map<String, PersistedMarker> loaded = new LinkedHashMap<>();
        if (!file.exists()) {
            return loaded;
        }
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.load(file);
        } catch (IOException | org.bukkit.configuration.InvalidConfigurationException ex) {
            plugin.getLogger().log(Level.SEVERE,
                    "Setup marker storage is unreadable; starting without persisted setup markers.", ex);
            return loaded;
        }
        if (!config.isConfigurationSection("markers")) {
            return loaded;
        }
        for (String index : config.getConfigurationSection("markers").getKeys(false)) {
            String path = "markers." + index;
            String worldName = config.getString(path + ".world", "");
            String blockData = config.getString(path + ".block-data", "");
            if (worldName.isBlank() || blockData.isBlank()) {
                plugin.getLogger().warning("Skipping malformed setup marker entry '" + index + "'.");
                continue;
            }
            PersistedMarker marker = new PersistedMarker(worldName,
                    config.getInt(path + ".x"), config.getInt(path + ".y"), config.getInt(path + ".z"),
                    blockData);
            loaded.put(marker.key(), marker);
        }
        return loaded;
    }

    public void save(Map<String, PersistedMarker> markers) {
        try {
            if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
                plugin.getLogger().warning("Could not create plugin data folder for setup markers.");
                return;
            }
            YamlConfiguration config = new YamlConfiguration();
            int index = 0;
            for (PersistedMarker marker : markers.values()) {
                String path = "markers." + index++;
                config.set(path + ".world", marker.worldName());
                config.set(path + ".x", marker.x());
                config.set(path + ".y", marker.y());
                config.set(path + ".z", marker.z());
                config.set(path + ".block-data", marker.blockData());
            }
            AtomicFiles.replace(file.toPath(), config.saveToString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException ex) {
            plugin.getLogger().log(Level.SEVERE, "Could not save setup markers.", ex);
        }
    }
}
