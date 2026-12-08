package org.enthusia.events.infrastructure;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.enthusia.events.EnthusiaEventsPlugin;
import org.enthusia.events.config.EventConfigService;
import org.enthusia.events.event.*;
import org.enthusia.events.gui.GuiStyle;
import org.enthusia.events.loot.LootTableService;
import org.enthusia.events.util.MoneyFormat;
import java.util.*;

/** Read-only inventory views. Persistent edits use explicit validated staff commands. */
public final class EventToolsGui implements Listener {
    private static final int CONTENT_SLOTS = 45;
    private static final int ACTION_SLOT = 49;
    private static final int CLOSE_SLOT = 50;
    private static final int NEXT_SLOT = 53;
    private static final int READINESS_SLOT = 31;
    /** Centred 7-wide grid over four rows, matching the stats GUI layout (E6). */
    private static final int[] BROWSE_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };
    private final EnthusiaEventsPlugin plugin;
    private final EventManager manager;
    private final MapSetupService maps;
    private final EventConfigService settings;
    private final LootTableService lootTables;
    public EventToolsGui(EnthusiaEventsPlugin plugin, EventManager manager, MapSetupService maps,
                         EventConfigService settings, LootTableService loot) {
        this.plugin = plugin; this.manager = manager; this.maps = maps; this.settings = settings; this.lootTables = loot;
    }
    private record View(String kind, EventType type, int tier, int page) implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }
    private ItemStack item(Material material, String name, List<String> lore) {
        var item = new ItemStack(material);
        var meta = item.getItemMeta();
        meta.setDisplayName("§6" + name);
        meta.setLore(lore.stream().map(line -> line.startsWith("§") ? line : "§7" + line).toList());
        item.setItemMeta(meta); return item;
    }
    /** Item whose name/lore already carry their colours (e.g. messages.yml lines). */
    private ItemStack itemRaw(Material material, String name, List<String> lore) {
        var item = new ItemStack(material);
        var meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        item.setItemMeta(meta); return item;
    }
    private Inventory inventory(View view, String title) {
        Inventory inv = Bukkit.createInventory(view, 54, title);
        GuiStyle.fill(inv);
        return inv;
    }
    private String displayName(EventType type) {
        EventDefinition definition = plugin.eventRegistry().definition(type);
        if (definition != null) return definition.displayName();
        // Types outside the enabled list (Speedbuilders) still get their
        // canonical display name from the registry's name map (G-1).
        return plugin.eventRegistry().displayNameFor(type);
    }
    public void browse(Player player) {
        Inventory inv = inventory(new View("browse", null, 0, 0), GuiStyle.title("Events • Browse"));
        EventType[] types = EventType.values();
        for (int i = 0; i < types.length && i < BROWSE_SLOTS.length; i++) {
            EventType type = types[i];
            EventDefinition definition = plugin.eventRegistry().definition(type);
            boolean enabled = definition != null && !manager.isEventDisabled(type);
            String availability = !enabled ? "Disabled" : maps.usableMapsFor(type).isEmpty() ? "Needs map setup"
                    : manager.isArenaResetting() ? "Arena resetting" : manager.hasSession() ? "Starts temporarily unavailable" : "Available";
            inv.setItem(BROWSE_SLOTS[i], item(settings.icon(type), displayName(type), List.of(
                    settings.description(type), availability,
                    plugin.messages().format("browse-gui-min-players", Map.of("min",
                            String.valueOf(settings.minPlayers(type, plugin.getConfig().getInt("events.min-players", 2))))),
                    plugin.messages().format("browse-gui-duration", Map.of("duration",
                            GuiStyle.formatDuration(settings.activePhaseSeconds(type, 300)))),
                    plugin.messages().format("browse-gui-reward", Map.of("amount",
                            MoneyFormat.format(settings.winnerReward(type, plugin.getConfig().getDouble("economy.winner-reward", 100.0D))))),
                    "Click for details")));
        }
        inv.setItem(ACTION_SLOT, item(Material.CLOCK, "Schedule", List.of(scheduleLabel(), "Click to inspect schedule")));
        inv.setItem(CLOSE_SLOT, GuiStyle.closeButton(plugin));
        player.openInventory(inv);
    }
    public String scheduleLabel() {
        if (!plugin.getConfig().getBoolean("schedule.enabled", false)) {
            return plugin.messages().get("schedule-gui-votes-off");
        }
        return plugin.messages().format("schedule-gui-next-vote", Map.of("time", manager.nextHourlyVoteLabel()));
    }
    public void schedule(Player player) {
        Inventory inv = inventory(new View("schedule", null, 0, 0), GuiStyle.title("Events • Schedule"));
        boolean enabled = plugin.getConfig().getBoolean("schedule.enabled", false);
        inv.setItem(13, itemRaw(Material.CLOCK, "§6Hourly vote", List.of(scheduleLabel(),
                "§7A vote chooses an event; this is not a guaranteed start.",
                "§7Minimum players and map readiness still apply.")));
        inv.setItem(29, itemRaw(Material.LEVER, "§6Autostart", List.of(
                plugin.messages().format("schedule-gui-autostart", Map.of("state", enabled ? "enabled" : "disabled")))));
        org.enthusia.events.event.EventDefinition queued = manager.queuedNext();
        inv.setItem(31, itemRaw(Material.CHEST, "§6Queue", List.of(queued == null
                ? plugin.messages().get("schedule-gui-queue-empty")
                : plugin.messages().format("schedule-gui-queue", Map.of("event", queued.displayName())))));
        List<EventType> disabled = manager.disabledEvents();
        inv.setItem(33, itemRaw(Material.BARRIER, "§6Disabled events", List.of(disabled.isEmpty()
                ? plugin.messages().get("schedule-gui-disabled-none")
                : plugin.messages().format("schedule-gui-disabled", Map.of("events",
                        String.join(", ", disabled.stream().map(this::displayName).toList()))))));
        back(inv);
        inv.setItem(CLOSE_SLOT, GuiStyle.closeButton(plugin));
        player.openInventory(inv);
    }
    private void back(Inventory inv) { inv.setItem(ACTION_SLOT, item(Material.ARROW, "Browse events", List.of("Click to return"))); }
    public void details(Player player, EventType type) {
        Inventory inv = inventory(new View("details", type, 0, 0), GuiStyle.title("Events • " + displayName(type)));
        inv.setItem(22, item(settings.icon(type), displayName(type), List.of(settings.description(type),
                "Configured maps: " + maps.mapsFor(type).size(), "Ready maps: " + maps.usableMapsFor(type).size(),
                plugin.messages().format("browse-gui-min-players", Map.of("min",
                        String.valueOf(settings.minPlayers(type, plugin.getConfig().getInt("events.min-players", 2))))),
                plugin.messages().format("browse-gui-duration", Map.of("duration",
                        GuiStyle.formatDuration(settings.activePhaseSeconds(type, 300)))),
                plugin.messages().format("browse-gui-reward", Map.of("amount",
                        MoneyFormat.format(settings.winnerReward(type, plugin.getConfig().getDouble("economy.winner-reward", 100.0D))))),
                "Use /event start " + type + " to request a start.")));
        if (player.hasPermission("enthusia.events.admin"))
            inv.setItem(READINESS_SLOT, item(Material.COMPARATOR, "Staff readiness", List.of("Click to inspect saved map validation")));
        back(inv);
        inv.setItem(CLOSE_SLOT, GuiStyle.closeButton(plugin));
        player.openInventory(inv);
    }
    public void readiness(Player player, EventType type, int page) {
        if (!player.hasPermission("enthusia.events.admin")) return;
        List<EventMap> list = maps.mapsFor(type);
        int maxPage = Math.max(0, (list.size() - 1) / CONTENT_SLOTS);
        int selectedPage = Math.max(0, Math.min(page, maxPage));
        Inventory inv = inventory(new View("readiness", type, 0, selectedPage), GuiStyle.title("Readiness • " + displayName(type)));
        for (int i = selectedPage * CONTENT_SLOTS; i < Math.min(list.size(), selectedPage * CONTENT_SLOTS + CONTENT_SLOTS); i++) {
            EventMap map = list.get(i);
            inv.setItem(i % CONTENT_SLOTS, readinessItem(map, type));
        }
        if (list.isEmpty()) inv.setItem(22, item(Material.BARRIER, "No saved maps", List.of("Create with /ee map create " + type + " <mapId>.")));
        // Every other view has a way out; readiness needs Back and Close too (FIX-6).
        inv.setItem(ACTION_SLOT, item(Material.ARROW, "Event details", List.of("Click to return")));
        inv.setItem(CLOSE_SLOT, GuiStyle.closeButton(plugin));
        pagination(inv, selectedPage, maxPage); player.openInventory(inv);
    }
    private ItemStack readinessItem(EventMap map, EventType type) {
        List<String> errors = maps.validate(map);
        var lines = new ArrayList<String>();
        lines.add(errors.isEmpty() ? "Ready" : "Needs setup");
        lines.add("World: " + map.worldName());
        lines.add("Spawns: " + String.join(", ", map.spawns().keySet()));
        lines.add("Areas: " + String.join(", ", map.areas().keySet()));
        lines.add("Points: " + String.join(", ", map.points().keySet()));
        lines.add("Chests by tier: " + map.chests().entrySet().stream().map(entry -> entry.getKey() + "=" + entry.getValue().size()).toList());
        lines.add("Generators: " + map.generators().keySet());
        lines.add("Checkpoints: " + map.checkpoints().keySet());
        lines.add("Region: " + (map.region() == null ? "missing" : map.region().minX() + "," + map.region().minY() + "," + map.region().minZ()
                + " to " + map.region().maxX() + "," + map.region().maxY() + "," + map.region().maxZ()));
        lines.addAll(errors);
        lines.add("Repair: /ee setup " + type + " " + map.id());
        lines.add("Inspect commands: /ee map help");
        return item(errors.isEmpty() ? Material.LIME_DYE : Material.RED_DYE, map.id(), lines);
    }
    public void loot(Player player, EventType type, int tier, int page, boolean sample) {
        if (!player.hasPermission("enthusia.events.admin")) return;
        var entries = lootTables.inspect(type, tier);
        int maxPage = sample ? 0 : Math.max(0, (entries.size() - 1) / CONTENT_SLOTS);
        int selectedPage = Math.max(0, Math.min(page, maxPage));
        Inventory inv = inventory(new View(sample ? "sample" : "loot", type, tier, selectedPage),
                GuiStyle.title((sample ? "Sample • " : "Loot • ") + displayName(type) + " " + tier));
        if (sample) fillSample(inv, type, tier);
        else fillLootTable(inv, entries, type, tier, selectedPage);
        var caps = lootTables.limits(type, tier);
        inv.setItem(48, item(Material.COMPARATOR, "Limits (0 = unlimited)", List.of("Armor: " + caps.maxArmor(),
                "Weapons: " + caps.maxWeapons(), "Total entries: " + caps.maxTotal(), "Edits blocked during events.")));
        inv.setItem(ACTION_SLOT, item(Material.CHEST, sample ? "Back to table" : "Sample roll", List.of("Preview only; items cannot be taken.")));
        inv.setItem(CLOSE_SLOT, GuiStyle.closeButton(plugin));
        pagination(inv, selectedPage, maxPage); player.openInventory(inv);
    }
    private void fillSample(Inventory inv, EventType type, int tier) {
        var rolled = lootTables.roll(type, tier);
        for (int i = 0; i < Math.min(CONTENT_SLOTS, rolled.size()); i++) inv.setItem(i, rolled.get(i));
        inv.setItem(47, item(Material.PAPER, "Rolled entries: " + rolled.size(),
                List.of("Showing the first " + Math.min(CONTENT_SLOTS, rolled.size()) + " entries.", "Sample only; no inventory transfer.")));
    }
    private void fillLootTable(Inventory inv, List<LootTableService.EntryView> entries, EventType type, int tier, int page) {
        for (int i = page * CONTENT_SLOTS; i < Math.min(entries.size(), page * CONTENT_SLOTS + CONTENT_SLOTS); i++) {
            var entry = entries.get(i);
            inv.setItem(i % CONTENT_SLOTS, item(entry.material(), entry.id(), List.of(
                    "Amount: " + entry.min() + "–" + entry.max(), "Chance: " + Math.round(entry.chance() * 100) + "%",
                    "Edit: /ee loot " + type + " " + tier + " edit " + entry.id() + " <min> <max> <chance>")));
        }
    }
    private void pagination(Inventory inv, int page, int max) {
        if (page > 0) inv.setItem(CONTENT_SLOTS, itemRaw(Material.ARROW, plugin.messages().get("gui-previous-page"), List.of("§7Click")));
        if (page < max) inv.setItem(NEXT_SLOT, itemRaw(Material.ARROW, plugin.messages().get("gui-next-page"), List.of("§7Click")));
    }
    @EventHandler public void click(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof View view)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || event.getRawSlot() < 0 || event.getRawSlot() >= 54) return;
        int slot = event.getRawSlot();
        // Never open inventories during InventoryClickEvent's transaction.
        Bukkit.getScheduler().runTask(plugin, () -> navigate(player, view, slot));
    }
    private void navigate(Player player, View view, int slot) {
        if (!player.isOnline()) return;
        // Every view now places the shared Close button at CLOSE_SLOT (FIX-6).
        if (slot == CLOSE_SLOT) {
            player.closeInventory();
            return;
        }
        switch (view.kind) {
            case "browse" -> navigateBrowse(player, slot);
            case "loot", "sample" -> navigateLoot(player, view, slot);
            case "readiness" -> {
                if (slot == ACTION_SLOT) details(player, view.type);
                else if (isPageSlot(slot)) readiness(player, view.type, nextPage(view, slot));
            }
            default -> navigateDetails(player, view, slot);
        }
    }
    private boolean isPageSlot(int slot) { return slot == CONTENT_SLOTS || slot == NEXT_SLOT; }
    private int nextPage(View view, int slot) { return view.page + (slot == CONTENT_SLOTS ? -1 : 1); }
    private void navigateBrowse(Player player, int slot) {
        for (int i = 0; i < BROWSE_SLOTS.length; i++) {
            if (BROWSE_SLOTS[i] == slot && i < EventType.values().length) {
                details(player, EventType.values()[i]);
                return;
            }
        }
        if (slot == ACTION_SLOT) schedule(player);
    }
    private void navigateLoot(Player player, View view, int slot) {
        if (slot == ACTION_SLOT) loot(player, view.type, view.tier, 0, view.kind.equals("loot"));
        else if (isPageSlot(slot)) loot(player, view.type, view.tier, nextPage(view, slot), false);
    }
    private void navigateDetails(Player player, View view, int slot) {
        if (slot == READINESS_SLOT && view.kind.equals("details")) readiness(player, view.type, 0);
        else if (slot == ACTION_SLOT) browse(player);
    }
    @EventHandler public void drag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof View) event.setCancelled(true);
    }
}
