package org.enthusia.events.command;

import org.enthusia.events.event.EventType;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PendingStartConfirmationsTest {

    private static final long WINDOW = 10_000L;

    @Test
    void firstRequestPromptsAndSecondIdenticalRequestConfirms() {
        PendingStartConfirmations tracker = new PendingStartConfirmations(WINDOW);
        UUID player = UUID.randomUUID();
        assertFalse(tracker.tryConfirm(player, EventType.SKYWARS, 1_000L));
        assertTrue(tracker.tryConfirm(player, EventType.SKYWARS, 5_000L));
    }

    @Test
    void confirmationIsConsumedSoAThirdRequestPromptsAgain() {
        PendingStartConfirmations tracker = new PendingStartConfirmations(WINDOW);
        UUID player = UUID.randomUUID();
        assertFalse(tracker.tryConfirm(player, EventType.SKYWARS, 1_000L));
        assertTrue(tracker.tryConfirm(player, EventType.SKYWARS, 2_000L));
        assertFalse(tracker.tryConfirm(player, EventType.SKYWARS, 3_000L));
    }

    @Test
    void expiredWindowPromptsAgain() {
        PendingStartConfirmations tracker = new PendingStartConfirmations(WINDOW);
        UUID player = UUID.randomUUID();
        assertFalse(tracker.tryConfirm(player, EventType.SKYWARS, 1_000L));
        assertFalse(tracker.tryConfirm(player, EventType.SKYWARS, 11_001L));
        assertTrue(tracker.tryConfirm(player, EventType.SKYWARS, 12_000L));
    }

    @Test
    void differentEventReplacesThePendingRequest() {
        PendingStartConfirmations tracker = new PendingStartConfirmations(WINDOW);
        UUID player = UUID.randomUUID();
        assertFalse(tracker.tryConfirm(player, EventType.SKYWARS, 1_000L));
        assertFalse(tracker.tryConfirm(player, EventType.BEDWARS, 2_000L));
        assertTrue(tracker.tryConfirm(player, EventType.BEDWARS, 3_000L));
    }

    @Test
    void playersAreTrackedIndependently() {
        PendingStartConfirmations tracker = new PendingStartConfirmations(WINDOW);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        assertFalse(tracker.tryConfirm(first, EventType.SKYWARS, 1_000L));
        assertFalse(tracker.tryConfirm(second, EventType.SKYWARS, 1_000L));
        assertTrue(tracker.tryConfirm(first, EventType.SKYWARS, 2_000L));
    }
}
