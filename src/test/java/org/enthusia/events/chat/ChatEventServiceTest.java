package org.enthusia.events.chat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChatEventServiceTest {

    @Test
    void halfwayWarningFiresHalfwayThroughTheWindow() {
        assertEquals(30L, ChatEventService.halfwayDelaySeconds(60L));
        assertEquals(30L, ChatEventService.secondsRemainingAtHalfway(60L));
    }

    @Test
    void oddWindowsRoundTheDelayDownAndReportTheTrueSecondsLeft() {
        // Default 45s window: warn after 22s, when 23s actually remain.
        assertEquals(22L, ChatEventService.halfwayDelaySeconds(45L));
        assertEquals(23L, ChatEventService.secondsRemainingAtHalfway(45L));
    }

    @Test
    void oneSecondWindowHasNoHalfwayWarning() {
        assertEquals(0L, ChatEventService.halfwayDelaySeconds(1L));
        assertEquals(1L, ChatEventService.secondsRemainingAtHalfway(1L));
    }
}
