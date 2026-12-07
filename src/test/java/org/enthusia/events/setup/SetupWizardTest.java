package org.enthusia.events.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

final class SetupWizardTest {
    @Test
    void validationItemCapitalisesLowercaseFragments() {
        assertEquals("Region is not set", SetupWizard.validationItem("region is not set"));
        assertEquals("Spectator spawn is required", SetupWizard.validationItem("spectator spawn is required"));
        assertEquals("At least one spawn point is required",
                SetupWizard.validationItem("at least one spawn point is required"));
    }

    @Test
    void validationItemKeepsSentencesAndTrimsWhitespace() {
        assertEquals("Map not found.", SetupWizard.validationItem("Map not found."));
        assertEquals("World is not set", SetupWizard.validationItem("  world is not set  "));
        assertEquals("", SetupWizard.validationItem(""));
        assertEquals("", SetupWizard.validationItem(null));
    }
}
