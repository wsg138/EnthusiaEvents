package org.enthusia.events.setup;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.enthusia.events.EnthusiaEventsPlugin;
import org.enthusia.events.infrastructure.AtomicFiles;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Disk persistence for setup-mode inventory snapshots (FIX-3). Setup mode
 * replaces a staff member's real inventory with palette tools; before this
 * store the only copy of that inventory lived in memory, so a server
 * restart during setup destroyed it. The file mirrors the event snapshot
 * layout (YAML + atomic replace) at a smaller scale.
 */
public final class SetupSnapshotStore {

    private final EnthusiaEventsPlugin plugin;
    private final File file;

    public SetupSnapshotStore(EnthusiaEventsPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "setup-snapshots.yml");
    }

    public Map<UUID, SetupInventorySnapshot> load() {
        Map<UUID, SetupInventorySnapshot> loaded = new LinkedHashMap<>();
        if (!file.exists()) {
            return loaded;
        }
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.load(file);
        } catch (IOException | org.bukkit.configuration.InvalidConfigurationException ex) {
            plugin.getLogger().log(Level.SEVERE,
                    "Setup snapshot storage is unreadable; starting without persisted setup snapshots.", ex);
            return loaded;
        }
        if (!config.isConfigurationSection("players")) {
            return loaded;
        }
        for (String key : config.getConfigurationSection("players").getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(key);
                String path = "players." + key;
                ItemStack offhand = config.getItemStack(path + ".offhand");
                loaded.put(uuid, new SetupInventorySnapshot(
                        itemStackArray(config.getList(path + ".contents"), 41),
                        itemStackArray(config.getList(path + ".armor"), 4),
                        offhand));
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("Skipping malformed setup snapshot entry '" + key + "'.");
            }
        }
        return loaded;
    }

    public void save(Map<UUID, SetupInventorySnapshot> snapshots) {
        try {
            if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
                plugin.getLogger().warning("Could not create plugin data folder for setup snapshots.");
                return;
            }
            YamlConfiguration config = new YamlConfiguration();
            for (Map.Entry<UUID, SetupInventorySnapshot> entry : snapshots.entrySet()) {
                String path = "players." + entry.getKey();
                SetupInventorySnapshot snapshot = entry.getValue();
                config.set(path + ".contents", nullableList(snapshot.contents()));
                config.set(path + ".armor", nullableList(snapshot.armor()));
                config.set(path + ".offhand", snapshot.offhand());
            }
            AtomicFiles.replace(file.toPath(), config.saveToString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException ex) {
            plugin.getLogger().log(Level.SEVERE, "Could not save setup inventory snapshots.", ex);
        }
    }

    private static List<ItemStack> nullableList(ItemStack[] items) {
        List<ItemStack> result = new ArrayList<>(items.length);
        for (ItemStack item : items) {
            result.add(item);
        }
        return result;
    }

    private static ItemStack[] itemStackArray(List<?> values, int fallbackSize) {
        if (values == null) {
            return new ItemStack[fallbackSize];
        }
        ItemStack[] items = new ItemStack[values.size()];
        for (int i = 0; i < values.size(); i++) {
            Object value = values.get(i);
            if (value instanceof ItemStack item) {
                items[i] = item;
            }
        }
        return items;
    }
}
