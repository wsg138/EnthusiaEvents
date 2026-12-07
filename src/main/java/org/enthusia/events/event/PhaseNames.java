package org.enthusia.events.event;

import org.enthusia.events.config.Messages;

import java.util.Locale;

/**
 * Player-facing names for session phases. The raw enum names (PRESTART,
 * TROPHY, ...) are state-machine vocabulary and must never reach a player's
 * screen; every surface renders phases through here instead.
 */
public final class PhaseNames {

    private PhaseNames() {
    }

    public static String displayName(Messages messages, EventPhase phase) {
        if (phase == null) {
            return "";
        }
        String key = "phase-" + phase.name().toLowerCase(Locale.ROOT);
        String value = messages.get(key);
        return value == null || value.isBlank() ? phase.name() : value;
    }
}
