package org.enthusia.events.kit;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.enthusia.events.EnthusiaEventsPlugin;
import org.enthusia.events.gui.GuiStyle;
import org.enthusia.events.event.EventManager;
import org.enthusia.events.event.EventPhase;
import org.enthusia.events.event.EventSession;
import org.enthusia.events.event.EventType;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class KitVoteListener implements Listener {

    private final EnthusiaEventsPlugin plugin;
    private final EventManager eventManager;
    private final EventKitService kitService;
    private final NamespacedKey kitKey;
    private final NamespacedKey pageKey;
    /** Hotbar page (0-based) per player, only used when there are more than 9 kits. */
    private final Map<UUID, Integer> kitPages = new ConcurrentHashMap<>();
    /**
     * This listener's mirror of kit votes. EventKitService exposes no tally accessor
     * (and winningKit() locks the result, so it must not be polled for display), so
     * counts are tallied here from the selections this listener records. The mirror
     * resets whenever the session changes.
     */
    private final Map<UUID, String> localVotes = new ConcurrentHashMap<>();
    private UUID tallySessionId;

    public KitVoteListener(EnthusiaEventsPlugin plugin, EventManager eventManager, EventKitService kitService) {
        this.plugin = plugin;
        this.eventManager = eventManager;
        this.kitService = kitService;
        this.kitKey = new NamespacedKey(plugin, "kit-vote");
        this.pageKey = new NamespacedKey(plugin, "kit-page");
    }

    private void syncTallySession() {
        EventSession session = eventManager.session();
        UUID id = session == null ? null : session.id();
        if (!java.util.Objects.equals(id, tallySessionId)) {
            tallySessionId = id;
            localVotes.clear();
            kitPages.clear();
        }
    }

    private Map<String, Integer> tally() {
        Map<String, Integer> counts = new HashMap<>();
        for (String kit : localVotes.values()) {
            counts.merge(kit, 1, Integer::sum);
        }
        return counts;
    }

    /** Leading kit key (most votes, name order breaks ties, mirroring EventKitService). */
    private String leadingKit(Map<String, Integer> counts) {
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()
                        .thenComparing(Map.Entry::getKey))
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse(null);
    }

    /** Kits per hotbar page: 9, or 8 when a page-turn item takes the last slot. */
    static int kitsPerPage(int kitCount) {
        return kitCount <= 9 ? 9 : 8;
    }

    static int pageCount(int kitCount) {
        return GuiStyle.pageCount(kitCount, kitsPerPage(kitCount));
    }

    public void giveVotingItems(Player player) {
        EventSession session = eventManager.session();
        if (session == null || !isKitVotingPhase(session) || !isFightEvent(session.definition().type())) {
            return;
        }
        List<EventKitService.EventKit> kits = kitService.kits();
        if (kits.isEmpty()) {
            return;
        }
        syncTallySession();
        Map<String, Integer> counts = tally();
        String leader = leadingKit(counts);
        int perPage = kitsPerPage(kits.size());
        int pages = pageCount(kits.size());
        int page = Math.max(0, Math.min(kitPages.getOrDefault(player.getUniqueId(), 0), pages - 1));
        int from = page * perPage;
        for (int i = 0; i < perPage; i++) {
            int index = from + i;
            player.getInventory().setItem(i, index < kits.size() ? kitItem(kits.get(index), counts, leader) : null);
        }
        if (pages > 1) {
            player.getInventory().setItem(8, pageItem(page, pages));
        }
        player.updateInventory();
    }

    private ItemStack pageItem(int page, int pages) {
        ItemStack item = new ItemStack(Material.ARROW);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(plugin.messages().get("kit-vote-more-kits"));
            meta.setLore(List.of(plugin.messages().format("kit-vote-page", Map.of(
                    "page", String.valueOf(page + 1),
                    "pages", String.valueOf(pages)))));
            meta.getPersistentDataContainer().set(pageKey, PersistentDataType.STRING, "next");
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK
                && event.getAction() != Action.LEFT_CLICK_AIR && event.getAction() != Action.LEFT_CLICK_BLOCK) {
            return;
        }
        EventSession session = eventManager.session();
        if (session == null || !isKitVotingPhase(session) || !eventManager.isEventPlayer(event.getPlayer().getUniqueId())) {
            return;
        }
        ItemStack item = event.getItem();
        if (item == null || !item.hasItemMeta()) {
            return;
        }
        if (item.getItemMeta().getPersistentDataContainer().has(pageKey, PersistentDataType.STRING)) {
            event.setCancelled(true);
            syncTallySession();
            int pages = pageCount(kitService.kits().size());
            if (pages > 1) {
                int next = (kitPages.getOrDefault(event.getPlayer().getUniqueId(), 0) + 1) % pages;
                kitPages.put(event.getPlayer().getUniqueId(), next);
                giveVotingItems(event.getPlayer());
            }
            return;
        }
        String kitName = item.getItemMeta().getPersistentDataContainer().get(kitKey, PersistentDataType.STRING);
        if (kitName == null) {
            return;
        }
        event.setCancelled(true);
        if (event.getPlayer().isSneaking()) {
            openPreview(event.getPlayer(), kitName);
            return;
        }
        if (kitService.selectKit(event.getPlayer(), kitName)) {
            syncTallySession();
            localVotes.put(event.getPlayer().getUniqueId(), kitName.toLowerCase(Locale.ROOT));
            // The PDC carries the lowercase kit key; the confirmation must
            // show the kit's display name like every other kit message (FIX-7).
            String displayName = kitService.kit(kitName).map(EventKitService.EventKit::name).orElse(kitName);
            plugin.messages().send(event.getPlayer(), "kit-selected", java.util.Map.of("kit", displayName));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getInventory().getHolder() instanceof KitPreviewHolder) {
            event.setCancelled(true);
            ItemStack clicked = event.getCurrentItem();
            if (clicked != null && clicked.getType() == Material.BARRIER
                    && event.getWhoClicked() instanceof Player clicker) {
                clicker.closeInventory();
            }
            return;
        }
        if (!(event.getWhoClicked() instanceof Player player) || !isVotingParticipant(player)) {
            return;
        }
        ItemStack hotbar = event.getHotbarButton() >= 0
                ? player.getInventory().getItem(event.getHotbarButton())
                : null;
        if (isKitVoteItem(event.getCurrentItem()) || isKitVoteItem(event.getCursor())
                || isKitVoteItem(hotbar) || isKitVoteItem(player.getInventory().getItemInOffHand())) {
            event.setCancelled(true);
            player.updateInventory();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !isVotingParticipant(player)) {
            return;
        }
        if (isKitVoteItem(event.getOldCursor())) {
            event.setCancelled(true);
            player.updateInventory();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (!isVotingParticipant(event.getPlayer())) {
            return;
        }
        if (isKitVoteItem(event.getMainHandItem()) || isKitVoteItem(event.getOffHandItem())) {
            event.setCancelled(true);
            event.getPlayer().updateInventory();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onDrop(PlayerDropItemEvent event) {
        if (isVotingParticipant(event.getPlayer()) && isKitVoteItem(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
            event.getPlayer().updateInventory();
        }
    }

    private boolean isVotingParticipant(Player player) {
        EventSession session = eventManager.session();
        return session != null && isKitVotingPhase(session) && isFightEvent(session.definition().type())
                && eventManager.isEventPlayer(player.getUniqueId());
    }

    private boolean isKitVoteItem(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return false;
        }
        var pdc = item.getItemMeta().getPersistentDataContainer();
        return pdc.has(kitKey, PersistentDataType.STRING) || pdc.has(pageKey, PersistentDataType.STRING);
    }

    private void openPreview(Player player, String kitName) {
        EventKitService.EventKit kit = kitService.kit(kitName).orElse(null);
        if (kit == null) {
            return;
        }
        Inventory inventory = Bukkit.createInventory(new KitPreviewHolder(), 54, GuiStyle.title("Kit Preview: " + kit.name()));
        GuiStyle.fill(inventory);
        int slot = 0;
        for (ItemStack item : kit.previewItems()) {
            if (slot >= inventory.getSize() - 1) {
                break;
            }
            inventory.setItem(slot++, item);
        }
        inventory.setItem(53, GuiStyle.closeButton(plugin));
        player.openInventory(inventory);
    }

    private ItemStack kitItem(EventKitService.EventKit kit, Map<String, Integer> counts, String leader) {
        ItemStack item = kit.previewItems().stream().findFirst().map(ItemStack::clone).orElseGet(() -> new ItemStack(Material.CHEST));
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            String key = kit.name().toLowerCase(Locale.ROOT);
            int votes = counts.getOrDefault(key, 0);
            java.util.List<String> lore = new java.util.ArrayList<>(List.of(
                    ChatColor.GRAY + "Right-click to vote for this kit.",
                    ChatColor.GRAY + "Sneak-right-click to preview.",
                    plugin.messages().format("kit-vote-count", Map.of("votes", String.valueOf(votes)))
            ));
            if (key.equals(leader) && votes > 0) {
                lore.add(plugin.messages().format("kit-vote-leading", Map.of(
                        "kit", kit.name(),
                        "votes", String.valueOf(votes))));
            }
            meta.setDisplayName(ChatColor.YELLOW + "Vote: " + kit.name());
            meta.setLore(lore);
            meta.getPersistentDataContainer().set(kitKey, PersistentDataType.STRING, key);
            item.setItemMeta(meta);
        }
        return item;
    }

    private boolean isKitVotingPhase(EventSession session) {
        return session.phase() == EventPhase.JOIN || session.phase() == EventPhase.COUNTDOWN;
    }

    public static boolean isFightEvent(EventType type) {
        return type == EventType.FIGHT_1V1 || type == EventType.FIGHT_2V2 || type == EventType.FIGHT_FFA;
    }

    private static final class KitPreviewHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }
}
