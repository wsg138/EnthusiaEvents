package org.enthusia.events.command;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Kit commands take the whole rest of the line as the kit name, so
 * multi-word kits ("Diamond SMP") are addressable by command.
 */
class AdminKitCommandHandlerTest {

    @Test
    void saveJoinsEveryWordOfTheName() {
        assertEquals("Diamond SMP",
                AdminKitCommandHandler.kitName(new String[]{"kit", "save", "Diamond", "SMP"}, 2));
        assertEquals("Diamond SMP No Shield",
                AdminKitCommandHandler.kitName(new String[]{"kit", "save", "Diamond", "SMP", "No", "Shield"}, 2));
    }

    @Test
    void selectJoinsEveryWordOfTheName() {
        assertEquals("Diamond SMP No Shield",
                AdminKitCommandHandler.kitName(new String[]{"kit", "select", "Diamond", "SMP", "No", "Shield"}, 2));
    }

    @Test
    void overrideJoinsWordsAfterThePlayerName() {
        assertEquals("Diamond SMP",
                AdminKitCommandHandler.kitName(new String[]{"kit", "override", "Steve", "Diamond", "SMP"}, 3));
    }

    @Test
    void singleWordNamesAreUnchanged() {
        assertEquals("Classic",
                AdminKitCommandHandler.kitName(new String[]{"kit", "select", "Classic"}, 2));
    }
}
