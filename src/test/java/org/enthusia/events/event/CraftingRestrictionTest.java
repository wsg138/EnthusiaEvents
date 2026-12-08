package org.enthusia.events.event;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F-T3: the crafting restriction must cover every event type except
 * SkyWars, only for event players, and its result-slot detection must
 * match the 2x2 inventory grid and the crafting table (and nothing else).
 * The classification API takes Bukkit enum names because Paper's
 * InventoryType cannot be class-loaded without a live server registry.
 */
class CraftingRestrictionTest {

    @Test
    void blockedForEventPlayersInEveryTypeExceptSkyWars() {
        for (EventType type : EventType.values()) {
            if (type == EventType.SKYWARS) {
                assertFalse(CraftingRestriction.craftingBlocked(true, type),
                        "SkyWars crafting must keep working");
            } else {
                assertTrue(CraftingRestriction.craftingBlocked(true, type),
                        "crafting must be blocked in " + type);
            }
        }
    }

    @Test
    void notBlockedForNonEventPlayers() {
        for (EventType type : EventType.values()) {
            assertFalse(CraftingRestriction.craftingBlocked(false, type),
                    "non-event players must be unaffected in " + type);
        }
    }

    @Test
    void notBlockedWithoutASessionType() {
        assertFalse(CraftingRestriction.craftingBlocked(true, null));
        assertFalse(CraftingRestriction.craftingBlocked(false, null));
    }

    @Test
    void resultSlotMatchesInventoryGridAndCraftingTable() {
        assertTrue(CraftingRestriction.isCraftingResultSlot("CRAFTING", "RESULT"));
        assertTrue(CraftingRestriction.isCraftingResultSlot("WORKBENCH", "RESULT"));
        assertTrue(CraftingRestriction.isCraftingResultSlot("PLAYER", "RESULT"));
    }

    @Test
    void nonResultSlotsNeverMatch() {
        for (String slotType : new String[]{"CONTAINER", "QUICKBAR", "ARMOR", "CRAFTING", "FUEL", "OUTSIDE"}) {
            assertFalse(CraftingRestriction.isCraftingResultSlot("CRAFTING", slotType),
                    "grid slot type " + slotType + " must stay clickable");
            assertFalse(CraftingRestriction.isCraftingResultSlot("WORKBENCH", slotType),
                    "table slot type " + slotType + " must stay clickable");
        }
    }

    @Test
    void resultSlotOfNonCraftingInventoriesDoesNotMatch() {
        assertFalse(CraftingRestriction.isCraftingResultSlot("CHEST", "RESULT"));
        assertFalse(CraftingRestriction.isCraftingResultSlot("ANVIL", "RESULT"));
        assertFalse(CraftingRestriction.isCraftingResultSlot("SMITHING", "RESULT"));
        assertFalse(CraftingRestriction.isCraftingResultSlot(null, "RESULT"));
        assertFalse(CraftingRestriction.isCraftingResultSlot("CRAFTING", null));
        assertFalse(CraftingRestriction.isCraftingResultSlot(null, null));
    }
}
