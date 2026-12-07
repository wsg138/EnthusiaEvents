package org.enthusia.events.kit;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.enthusia.events.EnthusiaEventsPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@SuppressWarnings("PMD.UseConcurrentHashMap")
public final class EventKitService {

    private final EnthusiaEventsPlugin plugin;
    private final File file;
    private final Map<String, EventKit> kits = new HashMap<>();
    private final Map<UUID, String> selectedKits = new HashMap<>();
    private String lockedWinningKit;

    public EventKitService(EnthusiaEventsPlugin plugin) {
        this.plugin = plugin;
        File directory = new File(plugin.getDataFolder(), "kits");
        if (!directory.exists() && !directory.mkdirs()) {
            plugin.getLogger().warning("Could not create kits folder.");
        }
        this.file = new File(directory, "kits.yml");
        reload();
    }

    public void reload() {
        kits.clear();
        lockedWinningKit = null;
        if (!file.exists()) {
            installDefaultKits();
            save();
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = yaml.getConfigurationSection("kits");
        if (root == null) {
            installDefaultKits();
            save();
            return;
        }
        for (String key : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(key);
            if (section == null) {
                continue;
            }
            // The display name is the kit's real name. Older files keyed the
            // section by the normalised name and kept the real name only in
            // display-name, which was never read back - so prefer it, and
            // fall back to the section key for files that predate the field.
            String name = displayName(key, section);
            kits.put(normalize(name), new EventKit(
                    name,
                    readItems(section, "contents", 36),
                    readItems(section, "armor", 4),
                    section.getItemStack("offhand")
            ));
        }
        if (kits.isEmpty()) {
            installDefaultKits();
            save();
        }
    }

    public boolean saveKit(Player player, String rawName) {
        String name = rawName == null ? "" : rawName.trim();
        String key = normalize(name);
        if (key.isBlank()) {
            return false;
        }
        kits.put(key, new EventKit(
                name,
                cloneArray(player.getInventory().getStorageContents(), 36),
                cloneArray(player.getInventory().getArmorContents(), 4),
                cloneItem(player.getInventory().getItemInOffHand())
        ));
        save();
        return true;
    }

    public boolean selectKit(Player player, String rawName) {
        String key = normalize(rawName);
        if (!kits.containsKey(key)) {
            return false;
        }
        selectedKits.put(player.getUniqueId(), key);
        return true;
    }

    public Optional<EventKit> selectedKit(Player player) {
        String selected = selectedKits.get(player.getUniqueId());
        if (selected != null && kits.containsKey(selected)) {
            return Optional.of(kits.get(selected));
        }
        return firstKit();
    }

    public void applySelectedKit(Player player) {
        selectedKit(player).ifPresent(kit -> {
            player.getInventory().setStorageContents(cloneArray(kit.contents(), 36));
            player.getInventory().setArmorContents(cloneArray(kit.armor(), 4));
            player.getInventory().setItemInOffHand(cloneItem(kit.offhand()));
            player.updateInventory();
        });
    }

    public void applyWinningKit(Player player) {
        winningKit().ifPresent(kit -> {
            player.getInventory().setStorageContents(cloneArray(kit.contents(), 36));
            player.getInventory().setArmorContents(cloneArray(kit.armor(), 4));
            player.getInventory().setItemInOffHand(cloneItem(kit.offhand()));
            player.updateInventory();
        });
    }

    /**
     * Resolve the Fight kit vote once and keep that result fixed for the entire event.
     * Every fighter and every later bracket round therefore receives the same kit.
     */
    public Optional<EventKit> winningKit() {
        if (lockedWinningKit != null) {
            EventKit locked = kits.get(lockedWinningKit);
            if (locked != null) {
                return Optional.of(locked);
            }
            lockedWinningKit = null;
        }

        Optional<EventKit> winner = resolveWinningKit();
        winner.ifPresent(kit -> lockedWinningKit = normalize(kit.name()));
        return winner;
    }

    /**
     * Live kit-vote standings for display (scoreboard/lore). Unlike
     * {@link #winningKit()} this never locks the result, so it is safe to
     * poll while voting is still open.
     */
    public Map<String, Long> kitVoteStandings() {
        return selectedKits.values().stream()
                .filter(kits::containsKey)
                .collect(java.util.stream.Collectors.groupingBy(value -> value, java.util.stream.Collectors.counting()));
    }

    private Optional<EventKit> resolveWinningKit() {
        if (selectedKits.isEmpty()) {
            return firstKit();
        }
        Map<String, Long> votes = selectedKits.values().stream()
                .filter(kits::containsKey)
                .collect(java.util.stream.Collectors.groupingBy(value -> value, java.util.stream.Collectors.counting()));
        return votes.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry::getKey))
                .map(entry -> kits.get(entry.getKey()))
                .findFirst()
                .or(this::firstKit);
    }

    public Optional<EventKit> kit(String rawName) {
        return Optional.ofNullable(kits.get(normalize(rawName)));
    }

    public Optional<EventKit> firstKit() {
        return kits.values().stream()
                .sorted(Comparator.comparing(EventKit::name, String.CASE_INSENSITIVE_ORDER))
                .findFirst();
    }

    public List<EventKit> kits() {
        return kits.values().stream()
                .sorted(Comparator.comparing(EventKit::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public void clearSelection(UUID uuid) {
        selectedKits.remove(uuid);
    }

    public void clearSelections() {
        selectedKits.clear();
        lockedWinningKit = null;
    }

    public String selectedKitName(Player player) {
        return selectedKit(player).map(EventKit::name).orElse("default");
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("config-version", 1);
        // This file is raw Bukkit serialisation and no human can safely
        // edit it (audit H4) - say so at the top of the file itself,
        // where the next person to open it will see it.
        yaml.setComments("config-version", List.of(
                "Generated by EnthusiaEvents - do not hand-edit this file.",
                "Items below are Bukkit-serialised; one wrong value can corrupt every kit.",
                "To change a kit, use /ee kit save <name> in game while holding the loadout."));
        for (EventKit kit : kits.values()) {
            String path = "kits." + normalize(kit.name());
            yaml.set(path + ".display-name", kit.name());
            writeItems(yaml, path + ".contents", kit.contents());
            writeItems(yaml, path + ".armor", kit.armor());
            if (kit.offhand() != null) {
                yaml.set(path + ".offhand", kit.offhand());
            }
        }
        try {
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Failed to save kits/kits.yml: " + e.getMessage());
        }
    }

    private void installDefaultKits() {
        kits.put("classic", new EventKit(
                "Classic",
                contents(
                        item(Material.IRON_SWORD, 1),
                        item(Material.BOW, 1),
                        item(Material.ARROW, 16),
                        item(Material.COOKED_BEEF, 8),
                        item(Material.GOLDEN_APPLE, 2)
                ),
                armor(Material.IRON_BOOTS, Material.IRON_LEGGINGS, Material.IRON_CHESTPLATE, Material.IRON_HELMET),
                null
        ));
        kits.put("archer", new EventKit(
                "Archer",
                contents(
                        item(Material.STONE_SWORD, 1),
                        item(Material.BOW, 1),
                        item(Material.ARROW, 32),
                        item(Material.COOKED_BEEF, 8),
                        item(Material.GOLDEN_APPLE, 1)
                ),
                armor(Material.CHAINMAIL_BOOTS, Material.CHAINMAIL_LEGGINGS, Material.CHAINMAIL_CHESTPLATE, Material.CHAINMAIL_HELMET),
                null
        ));
        kits.put("heavy", new EventKit(
                "Heavy",
                contents(
                        item(Material.DIAMOND_AXE, 1),
                        item(Material.CROSSBOW, 1),
                        item(Material.ARROW, 12),
                        item(Material.COOKED_BEEF, 8),
                        item(Material.GOLDEN_APPLE, 3)
                ),
                armor(Material.IRON_BOOTS, Material.IRON_LEGGINGS, Material.DIAMOND_CHESTPLATE, Material.IRON_HELMET),
                item(Material.SHIELD, 1)
        ));
    }

    private ItemStack[] contents(ItemStack... items) {
        ItemStack[] contents = new ItemStack[36];
        System.arraycopy(items, 0, contents, 0, Math.min(items.length, contents.length));
        return contents;
    }

    private ItemStack[] armor(Material boots, Material leggings, Material chestplate, Material helmet) {
        return new ItemStack[]{
                item(boots, 1),
                item(leggings, 1),
                item(chestplate, 1),
                item(helmet, 1)
        };
    }

    private ItemStack item(Material material, int amount) {
        return new ItemStack(material, amount);
    }

    private ItemStack[] readItems(ConfigurationSection section, String key, int size) {
        ItemStack[] items = new ItemStack[size];
        ConfigurationSection itemSection = section.getConfigurationSection(key);
        if (itemSection == null) {
            return items;
        }
        for (String slotKey : itemSection.getKeys(false)) {
            try {
                int slot = Integer.parseInt(slotKey);
                if (slot >= 0 && slot < size) {
                    items[slot] = itemSection.getItemStack(slotKey);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return items;
    }

    private void writeItems(YamlConfiguration yaml, String path, ItemStack[] items) {
        for (int slot = 0; slot < items.length; slot++) {
            if (items[slot] != null) {
                yaml.set(path + "." + slot, items[slot]);
            }
        }
    }

    private ItemStack[] cloneArray(ItemStack[] source, int size) {
        ItemStack[] copy = new ItemStack[size];
        if (source == null) {
            return copy;
        }
        for (int i = 0; i < Math.min(source.length, size); i++) {
            copy[i] = cloneItem(source[i]);
        }
        return copy;
    }

    private ItemStack cloneItem(ItemStack item) {
        return item == null ? null : item.clone();
    }

    private String normalize(String value) {
        return ChatColor.stripColor(value == null ? "" : value)
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9_-]", "");
    }

    private static String displayName(String key, ConfigurationSection section) {
        String displayName = section.getString("display-name");
        return displayName == null || displayName.isBlank() ? key : displayName.trim();
    }

    /**
     * An empty offhand comes back from Bukkit as an air stack, not null.
     * Normalise it to null so kits never serialise (or preview) a phantom
     * air item; old files that already contain the air entry load the same.
     */
    private static ItemStack nullIfAir(ItemStack item) {
        return item == null || item.getType() == Material.AIR || item.getAmount() <= 0 ? null : item;
    }

    public record EventKit(String name, ItemStack[] contents, ItemStack[] armor, ItemStack offhand) {
        public EventKit {
            offhand = nullIfAir(offhand);
        }


        public List<ItemStack> previewItems() {
            List<ItemStack> items = new ArrayList<>();
            for (ItemStack item : armor) {
                if (item != null) {
                    items.add(item.clone());
                }
            }
            for (ItemStack item : contents) {
                if (item != null) {
                    items.add(item.clone());
                }
            }
            if (offhand != null) {
                items.add(offhand.clone());
            }
            return items;
        }
    }
}
