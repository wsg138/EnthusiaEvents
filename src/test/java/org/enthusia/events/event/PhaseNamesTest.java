package org.enthusia.events.event;

import org.enthusia.events.config.Messages;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Audit C2: players must see phase display names ("Waiting for players",
 * "Live"), never raw enum constants (JOIN, PRESTART).
 */
class PhaseNamesTest {

    @Test
    void rendersConfiguredDisplayNames() {
        Messages messages = mock(Messages.class);
        when(messages.get("phase-join")).thenReturn("Waiting for players");
        when(messages.get("phase-prestart")).thenReturn("Starting");
        when(messages.get("phase-active")).thenReturn("Live");
        when(messages.get("phase-trophy")).thenReturn("Trophy room");

        assertEquals("Waiting for players", PhaseNames.displayName(messages, EventPhase.JOIN));
        assertEquals("Starting", PhaseNames.displayName(messages, EventPhase.PRESTART));
        assertEquals("Live", PhaseNames.displayName(messages, EventPhase.ACTIVE));
        assertEquals("Trophy room", PhaseNames.displayName(messages, EventPhase.TROPHY));
    }

    @Test
    void fallsBackToEnumNameWhenNoDisplayNameConfigured() {
        Messages messages = mock(Messages.class);
        when(messages.get("phase-vote")).thenReturn("");
        assertEquals("VOTE", PhaseNames.displayName(messages, EventPhase.VOTE));
        assertEquals("", PhaseNames.displayName(messages, null));
    }
}
