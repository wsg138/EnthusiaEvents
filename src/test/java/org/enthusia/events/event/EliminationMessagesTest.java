package org.enthusia.events.event;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EliminationMessagesTest {

    @Test
    void knownReasonCodesMapToPlayerSentences() {
        assertEquals("elimination-reason-died", EliminationMessages.resolve("died").reasonKey());
        assertEquals("elimination-reason-final-death", EliminationMessages.resolve("final death").reasonKey());
        assertEquals("elimination-reason-fell", EliminationMessages.resolve("fell out of the arena").reasonKey());
        assertEquals("elimination-reason-red-light", EliminationMessages.resolve("moved on red light").reasonKey());
        assertEquals("elimination-reason-hot-potato", EliminationMessages.resolve("held the hot potato too long").reasonKey());
        assertEquals("elimination-reason-wrong-color", EliminationMessages.resolve("stood on the wrong color").reasonKey());
    }

    @Test
    void blockPartyRoundsReasonCarriesTheRoundCount() {
        EliminationMessages.Resolution resolution = EliminationMessages.resolve("after 7 rounds");
        assertEquals("elimination-reason-rounds", resolution.reasonKey());
        assertEquals(Map.of("rounds", "7"), resolution.placeholders());
    }

    @Test
    void unknownReasonsFallBackToTheRawReason() {
        EliminationMessages.Resolution resolution = EliminationMessages.resolve("was turned into a frog");
        assertEquals("elimination-reason-generic", resolution.reasonKey());
        assertEquals(Map.of("reason", "was turned into a frog"), resolution.placeholders());
    }

    @Test
    void matchingIsCaseInsensitiveAndNullSafe() {
        assertEquals("elimination-reason-died", EliminationMessages.resolve("Died").reasonKey());
        assertEquals("elimination-reason-generic", EliminationMessages.resolve(null).reasonKey());
    }
}
