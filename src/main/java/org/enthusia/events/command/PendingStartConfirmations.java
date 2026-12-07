package org.enthusia.events.command;

import org.enthusia.events.event.EventType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Tracks "are you sure?" prompts for paid event starts on the command path:
 * the first /event start &lt;event&gt; only prints the price, and a repeat of
 * the same command inside the window is the confirmation that charges.
 */
public final class PendingStartConfirmations {

    private final long windowMillis;
    private final Map<UUID, Pending> pending = new HashMap<>();

    private record Pending(EventType type, long expiresAtMillis) {
    }

    public PendingStartConfirmations(long windowMillis) {
        this.windowMillis = windowMillis;
    }

    /**
     * Returns true when this call confirms a matching pending request (and
     * consumes it). Otherwise records or replaces the pending request and
     * returns false, meaning the caller should show the price prompt.
     */
    public boolean tryConfirm(UUID playerId, EventType type, long nowMillis) {
        Pending current = pending.get(playerId);
        if (current != null && current.type() == type && nowMillis <= current.expiresAtMillis()) {
            pending.remove(playerId);
            return true;
        }
        pending.put(playerId, new Pending(type, nowMillis + windowMillis));
        return false;
    }

    public void clear(UUID playerId) {
        pending.remove(playerId);
    }
}
