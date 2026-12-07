package org.enthusia.events.gui;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.enthusia.events.EnthusiaEventsPlugin;

import java.util.List;

/**
 * Shared house style for the plugin's GUIs, matching the stats GUI
 * (dark-aqua titles, grey stained-glass filler, Back/Close discipline).
 * Pure layout/format helpers are static and unit-tested.
 */
public final class GuiStyle {

    private GuiStyle() {
    }

    /** Title in the house style, e.g. GuiStyle.title("Event Vote"). */
    public static String title(String text) {
        return ChatColor.DARK_AQUA + text;
    }

    public static ItemStack filler() {
        ItemStack item = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(" ");
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        return item;
    }

    /** Fill every slot with filler panes; callers overwrite the slots they use. */
    public static void fill(Inventory inventory) {
        ItemStack filler = filler();
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, filler);
        }
    }

    public static ItemStack button(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        return item;
    }

    /** Close button labelled from messages.yml (gui-close). */
    public static ItemStack closeButton(EnthusiaEventsPlugin plugin) {
        return button(Material.BARRIER, plugin.messages().get("gui-close"), List.of());
    }

    /** Back button labelled from messages.yml (gui-back). */
    public static ItemStack backButton(EnthusiaEventsPlugin plugin) {
        return button(Material.ARROW, plugin.messages().get("gui-back"), List.of());
    }

    /**
     * First slot of a centred run of {@code count} items inside one 9-wide row
     * that starts at {@code rowStart}. Counts above 9 start at the row start.
     */
    public static int centeredStart(int rowStart, int count) {
        if (count <= 0 || count >= 9) {
            return rowStart;
        }
        return rowStart + (9 - count) / 2;
    }

    /** Number of pages needed for {@code total} items at {@code pageSize} per page (at least 1). */
    public static int pageCount(int total, int pageSize) {
        if (pageSize <= 0) {
            return 1;
        }
        return Math.max(1, (total + pageSize - 1) / pageSize);
    }

    /** Clamp a 1-based page into [1, pageCount]. */
    public static int clampPage(int page, int total, int pageSize) {
        return Math.max(1, Math.min(page, pageCount(total, pageSize)));
    }

    /** "600" -&gt; "10 minutes", "90" -&gt; "1m 30s", "45" -&gt; "45 seconds". */
    public static String formatDuration(long seconds) {
        if (seconds >= 60 && seconds % 60 == 0) {
            long minutes = seconds / 60;
            return minutes + " minute" + (minutes == 1 ? "" : "s");
        }
        if (seconds > 60) {
            return (seconds / 60) + "m " + (seconds % 60) + "s";
        }
        return seconds + " second" + (seconds == 1 ? "" : "s");
    }
}
