package org.enthusia.events.event;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.enthusia.events.EnthusiaEventsPlugin;

import java.util.List;
import java.util.UUID;

/**
 * Tools for eliminated players and voluntary spectators (audit F2). Being
 * knocked out used to mean floating in bare spectator mode with an empty
 * hotbar and no explanation; now a spectator gets a teleporter compass, a
 * leave door, and one line saying what they are for.
 */
public final class SpectatorToolsListener implements Listener {

    private static final String TOOL_COMPASS = "compass";
    private static final String TOOL_LEAVE = "leave";

    private final EnthusiaEventsPlugin plugin;
    private final EventManager eventManager;
    private final NamespacedKey toolKey;
    private final NamespacedKey targetKey;

    public SpectatorToolsListener(EnthusiaEventsPlugin plugin, EventManager eventManager) {
        this.plugin = plugin;
        this.eventManager = eventManager;
        this.toolKey = new NamespacedKey(plugin, "spectator-tool");
        this.targetKey = new NamespacedKey(plugin, "spectator-target");
    }

    /** Puts the compass (slot 0) and leave door (slot 8) in a new spectator's hotbar. */
    public void giveTools(Player player) {
        player.getInventory().setItem(0, toolItem(Material.COMPASS, TOOL_COMPASS,
                plugin.messages().get("spectator-compass-name"),
                plugin.messages().get("spectator-compass-lore")));
        player.getInventory().setItem(8, toolItem(Material.OAK_DOOR, TOOL_LEAVE,
                plugin.messages().get("spectator-leave-name"),
                plugin.messages().get("spectator-leave-lore")));
        player.updateInventory();
    }

    private ItemStack toolItem(Material material, String tool, String name, String lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(List.of(lore));
        meta.getPersistentDataContainer().set(toolKey, PersistentDataType.STRING, tool);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isSpectator(Player player) {
        EventSession session = eventManager.session();
        return session != null && session.spectators().contains(player.getUniqueId());
    }

    private String toolOf(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return null;
        }
        return item.getItemMeta().getPersistentDataContainer().get(toolKey, PersistentDataType.STRING);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (!isSpectator(player)) {
            return;
        }
        String tool = toolOf(event.getItem());
        if (tool == null) {
            return;
        }
        event.setCancelled(true);
        if (TOOL_LEAVE.equals(tool)) {
            eventManager.leave(player);
        } else if (TOOL_COMPASS.equals(tool)) {
            openTeleporter(player);
        }
    }

    private void openTeleporter(Player spectator) {
        EventSession session = eventManager.session();
        if (session == null) {
            return;
        }
        List<Player> targets = session.participants().stream()
                .map(Bukkit::getPlayer)
                .filter(java.util.Objects::nonNull)
                .toList();
        if (targets.isEmpty()) {
            plugin.messages().send(spectator, "spectator-gui-empty");
            return;
        }
        int size = Math.min(54, Math.max(9, (targets.size() + 8) / 9 * 9));
        Inventory inventory = Bukkit.createInventory(new TeleporterHolder(), size,
                plugin.messages().get("spectator-gui-title"));
        int slot = 0;
        for (Player target : targets) {
            if (slot >= inventory.getSize()) {
                break;
            }
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            if (head.getItemMeta() instanceof SkullMeta skull) {
                skull.setOwningPlayer(target);
                skull.setDisplayName("§e" + target.getName());
                skull.getPersistentDataContainer().set(targetKey, PersistentDataType.STRING,
                        target.getUniqueId().toString());
                head.setItemMeta(skull);
            }
            inventory.setItem(slot++, head);
        }
        spectator.openInventory(inventory);
    }

    /**
     * The tools are explicitly pinned, not just implicitly protected by
     * spectator gamemode: a spectator can never drop them or move them out
     * of their hotbar slots.
     */
    @EventHandler
    public void onDrop(org.bukkit.event.player.PlayerDropItemEvent event) {
        if (isSpectator(event.getPlayer()) && toolOf(event.getItemDrop().getItemStack()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onOwnInventoryClick(InventoryClickEvent event) {
        if (event.getInventory().getHolder() instanceof TeleporterHolder) {
            return;
        }
        if (!(event.getWhoClicked() instanceof Player player) || !isSpectator(player)) {
            return;
        }
        if (toolOf(event.getCurrentItem()) != null || toolOf(event.getCursor()) != null) {
            event.setCancelled(true);
            return;
        }
        // Number-key swaps move the hotbar item without it ever being the
        // current or cursor item; the tool must not be swapped away either.
        int hotbarButton = event.getHotbarButton();
        if (hotbarButton >= 0 && toolOf(player.getInventory().getItem(hotbarButton)) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrag(org.bukkit.event.inventory.InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !isSpectator(player)) {
            return;
        }
        if (toolOf(event.getOldCursor()) != null
                || event.getNewItems().values().stream().anyMatch(item -> toolOf(item) != null)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onTeleporterClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof TeleporterHolder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player spectator) || !isSpectator(spectator)) {
            return;
        }
        ItemStack current = event.getCurrentItem();
        if (current == null || !current.hasItemMeta()) {
            return;
        }
        String raw = current.getItemMeta().getPersistentDataContainer()
                .get(targetKey, PersistentDataType.STRING);
        if (raw == null) {
            return;
        }
        Player target = Bukkit.getPlayer(UUID.fromString(raw));
        spectator.closeInventory();
        if (target != null) {
            eventManager.teleportSpectator(spectator, target);
        }
    }

    private static final class TeleporterHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }
}
