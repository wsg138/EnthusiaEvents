package org.enthusia.events.event;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EventSessionPlacementTest {

    private EventSession session(int starters) {
        EventSession session = new EventSession(
                new EventDefinition(EventType.FIGHT_FFA, "Fight FFA", Material.IRON_SWORD, "", false, false, true),
                EventPhase.ACTIVE);
        session.startingPlayerCount(starters);
        return session;
    }

    @Test
    void eliminationPlacementsCountBackFromTheStartingField() {
        EventSession session = session(4);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID third = UUID.randomUUID();
        UUID winner = UUID.randomUUID();
        // Four players: first out places 4th, next 3rd, last out 2nd.
        session.recordPlacement(first, 3);
        session.recordPlacement(second, 2);
        session.recordPlacement(third, 1);

        List<UUID> ranked = List.of(winner);
        assertEquals(4, session.placementFor(first, ranked));
        assertEquals(3, session.placementFor(second, ranked));
        assertEquals(2, session.placementFor(third, ranked));
        assertEquals(4, session.placementTotal(third, ranked));
    }

    @Test
    void twoPlayerFinalLoserIsSecondOfTwo() {
        EventSession session = session(2);
        UUID loser = UUID.randomUUID();
        session.recordPlacement(loser, 1);
        assertEquals(2, session.placementFor(loser, List.of(UUID.randomUUID())));
        assertEquals(2, session.placementTotal(loser, List.of(UUID.randomUUID())));
    }

    @Test
    void firstRecordWinsForRepeatedElimination() {
        EventSession session = session(8);
        UUID player = UUID.randomUUID();
        session.recordPlacement(player, 5);
        session.recordPlacement(player, 2);
        assertEquals(6, session.placementFor(player, List.of()));
    }

    @Test
    void rankedListFallbackCoversRaceAndScoreEvents() {
        EventSession session = session(6);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID third = UUID.randomUUID();
        List<UUID> ranked = List.of(first, second, third);
        // No recorded placements: position in the ordered ranking is used,
        // the winner (index 0) is not a "placement line" case.
        assertEquals(-1, session.placementFor(first, ranked));
        assertEquals(2, session.placementFor(second, ranked));
        assertEquals(3, session.placementFor(third, ranked));
        assertEquals(6, session.placementTotal(third, ranked));
    }

    @Test
    void unrecordedPlayerHasNoPlacement() {
        EventSession session = session(8);
        assertEquals(-1, session.placementFor(UUID.randomUUID(), List.of(UUID.randomUUID())));
    }
}
