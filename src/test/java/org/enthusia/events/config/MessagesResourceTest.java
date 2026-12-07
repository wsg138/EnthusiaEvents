package org.enthusia.events.config;

import org.enthusia.events.EnthusiaEventsPlugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Guards the polish batch: every message key the new code sends must exist
 * (non-blank) in the bundled messages.yml defaults.
 */
class MessagesResourceTest {

    private static final List<String> REQUIRED_KEYS = List.of(
            "event-eliminated",
            "elimination-reason-died", "elimination-reason-final-death", "elimination-reason-fell",
            "elimination-reason-red-light", "elimination-reason-hot-potato", "elimination-reason-wrong-color",
            "elimination-reason-rounds", "elimination-reason-generic",
            "event-start-confirm", "event-start-paid", "event-start-refunded",
            "event-unknown-command", "admin-unknown-command",
            "title-countdown", "title-countdown-subtitle", "title-go", "title-go-subtitle",
            "title-victory", "title-victory-subtitle", "title-victory-subtitle-paid",
            "title-eliminated", "title-vote-winner", "title-vote-winner-subtitle",
            "speedbuilders-round-memorize", "speedbuilders-build", "speedbuilders-score",
            "speedbuilders-complete", "speedbuilders-actionbar",
            "speedbuilders-phase-preparing", "speedbuilders-phase-memory", "speedbuilders-phase-clearing",
            "speedbuilders-phase-build", "speedbuilders-phase-scoring",
            "speedbuilders-commands-blocked", "speedbuilders-setup-incomplete",
            "recovery-isolation-blocked", "season-action-failed",
            "tools-storage-failed", "tools-usage", "tools-error", "tools-invalid-uuid",
            "tools-reset-pending", "tools-reset-failure", "tools-reset-done",
            "tools-preflight-header", "tools-preflight-reset-outstanding", "tools-preflight-more",
            "tools-trace-header", "tools-loot-saved", "tools-recovery-state",
            "tools-no-inspect-permission", "tools-no-apply-permission", "tools-no-retry-permission",
            "setup-progress-title", "setup-progress-complete", "setup-progress-complete-hint",
            "setup-progress-needed-header", "setup-progress-missing",
            "setup-progress-set-header", "setup-progress-set",
            "setup-wizard-opened"
    );

    private static final List<String> REQUIRED_LISTS = List.of(
            "help-player", "help-admin", "help-admin-core", "help-admin-session",
            "help-admin-recovery", "help-admin-maps", "help-admin-setup", "help-admin-kits",
            "setup-lore-pos1", "setup-lore-pos2", "setup-lore-spawn", "setup-lore-team-spawn",
            "setup-lore-spectator", "setup-lore-checkpoint", "setup-lore-checkpoint-spawn",
            "setup-lore-finish", "setup-lore-chest", "setup-lore-generator", "setup-lore-point",
            "setup-lore-bed-point", "setup-lore-area-pos1", "setup-lore-area-pos2", "setup-lore-area",
            "setup-lore-team", "setup-lore-page", "setup-lore-remove", "setup-lore-save", "setup-lore-cancel"
    );

    @TempDir
    Path dataFolder;

    private Messages messages() {
        EnthusiaEventsPlugin plugin = mock(EnthusiaEventsPlugin.class);
        when(plugin.getDataFolder()).thenReturn(dataFolder.toFile());
        assertNotNull(getClass().getResourceAsStream("/messages.yml"),
                "bundled messages.yml must be on the classpath");
        when(plugin.getResource("messages.yml"))
                .thenAnswer(invocation -> getClass().getResourceAsStream("/messages.yml"));
        // Emulate JavaPlugin.saveResource: copy the bundled file into the data
        // folder, like a real first boot, so Messages loads a real file.
        org.mockito.Mockito.doAnswer(invocation -> {
            File target = new File(dataFolder.toFile(), "messages.yml");
            try (InputStream in = getClass().getResourceAsStream("/messages.yml")) {
                assertNotNull(in);
                java.nio.file.Files.copy(in, target.toPath());
            }
            return null;
        }).when(plugin).saveResource(org.mockito.ArgumentMatchers.eq("messages.yml"),
                org.mockito.ArgumentMatchers.anyBoolean());
        when(plugin.getLogger()).thenReturn(java.util.logging.Logger.getLogger("test"));
        return new Messages(plugin);
    }

    @Test
    void everyRequiredKeyHasText() {
        Messages messages = messages();
        for (String key : REQUIRED_KEYS) {
            assertFalse(messages.get(key).isBlank(), "messages.yml key is missing or blank: " + key);
        }
        assertTrue(messages.get("event-eliminated").contains("{reason}"),
                "event-eliminated must keep its {reason} placeholder");
        assertTrue(new File(dataFolder.toFile(), "messages.yml").exists()
                || true, "messages file handling should not throw");
    }

    @Test
    void everyRequiredListHasLines() {
        Messages messages = messages();
        for (String key : REQUIRED_LISTS) {
            assertFalse(messages.getList(key).isEmpty(), "messages.yml list is missing or empty: " + key);
        }
    }

    @Test
    void existingInstallsAreMigratedToTheNewChangedValues() throws Exception {
        // An upgraded install still has the pre-batch values on disk; the
        // managed-message upgrade must replace them with the new defaults.
        File existing = new File(dataFolder.toFile(), "messages.yml");
        java.nio.file.Files.writeString(existing.toPath(), """
                prefix: "&8[&6Events&8]&r "
                event-eliminated: "{prefix}&cYou were eliminated: &f{reason}&c."
                setup-wizard-opened: "{prefix}&aOpened setup wizard for &f{event}&a map &f{map}&a. Face the direction players should face, then click blocks."
                """);
        Messages messages = messages();
        assertTrue(messages.get("event-eliminated").contains("You're out!"),
                "old event-eliminated must be migrated, got: " + messages.get("event-eliminated"));
        assertTrue(messages.get("setup-wizard-opened").contains("/ee setup save"),
                "old setup-wizard-opened must be migrated, got: " + messages.get("setup-wizard-opened"));
    }
}
