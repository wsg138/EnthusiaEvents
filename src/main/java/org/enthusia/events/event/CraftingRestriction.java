package org.enthusia.events.event;

import java.util.Set;

/**
 * Pure decision logic for the event crafting restriction (TESTING.md:
 * "Crafting is blocked for event players in every event except SkyWars").
 *
 * Kept free of session/plugin state so the rule can be unit-tested. The
 * inventory/slot classification takes Bukkit enum names as strings
 * because Paper's InventoryType cannot be class-loaded without a live
 * server registry; the listener passes {@code Enum.name()} values in.
 * The population is exactly the one the original CraftItemEvent guard
 * used: anyone {@code EventManager.isEventPlayer} reports (participants
 * and spectators) while a session exists, in any session phase.
 */
public final class CraftingRestriction {

    private static final Set<String> CRAFTING_VIEW_TYPES = Set.of("CRAFTING", "WORKBENCH", "PLAYER");
    private static final String RESULT_SLOT = "RESULT";

    private CraftingRestriction() {
    }

    /**
     * Whether crafting must be blocked for a player: event players only,
     * and SkyWars is the single exception where crafting keeps working.
     */
    public static boolean craftingBlocked(boolean eventPlayer, EventType type) {
        return eventPlayer && type != null && type != EventType.SKYWARS;
    }

    /**
     * Whether a click lands on the result slot of a crafting view: the
     * 2x2 player-inventory grid (top inventory type CRAFTING; some forks
     * report the player view as PLAYER) or a crafting table (WORKBENCH).
     * A RESULT slot type only ever occurs on a crafting view, so matching
     * it on these types cannot hit shop/storage GUIs. Every take style
     * (single click, shift-click mass craft, number-key swap, drop key)
     * reaches the result through an InventoryClickEvent on this slot.
     */
    public static boolean isCraftingResultSlot(String inventoryTypeName, String slotTypeName) {
        return RESULT_SLOT.equals(slotTypeName)
                && inventoryTypeName != null
                && CRAFTING_VIEW_TYPES.contains(inventoryTypeName);
    }
}
