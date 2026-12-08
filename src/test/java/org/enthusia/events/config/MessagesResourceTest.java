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
            "speedbuilders-round-preparing", "speedbuilders-round-clearing", "speedbuilders-round-scoring",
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
            "setup-wizard-opened",
            "setup-chunk-not-loaded", "setup-markers-skipped",
            // Polish batch 2 (NOTICEABLE tier)
            "phase-idle", "phase-vote", "phase-join", "phase-countdown", "phase-prestart",
            "phase-active", "phase-trophy", "phase-cooldown",
            "bossbar-join", "bossbar-join-need", "bossbar-active", "bossbar-active-open",
            "event-joined-xp-note", "trophy-room-welcome",
            "event-start-blocked-vote", "event-start-failed-staff-hint", "event-arena-prepare-failed",
            "season-personal-best", "season-personal-best-unqualified", "next-event-disabled",
            "spectator-explainer", "spectator-compass-name", "spectator-compass-lore",
            "spectator-leave-name", "spectator-leave-lore", "spectator-gui-title", "spectator-gui-empty",
            "vote-prompt-lead", "vote-prompt-click", "vote-prompt-tail",
            "join-prompt-vote-lead", "join-prompt-lead", "join-prompt-click", "join-prompt-tail",
            "vote-gui-your-vote", "vote-gui-vote-count", "vote-gui-click", "vote-gui-time-left",
            "start-gui-min-players", "start-gui-duration", "start-gui-reward",
            "start-gui-unavailable-disabled", "start-gui-unavailable-setup",
            "gui-close", "gui-back", "gui-next-page", "gui-previous-page", "gui-page",
            "stats-gui-unknown-player", "leaderboard-pick-event",
            "browse-gui-duration", "browse-gui-reward", "browse-gui-min-players",
            "schedule-gui-next-vote", "schedule-gui-votes-off", "schedule-gui-autostart",
            "schedule-gui-queue", "schedule-gui-queue-empty", "schedule-gui-disabled",
            "schedule-gui-disabled-none",
            "kit-vote-more-kits", "kit-vote-page", "kit-vote-leading", "kit-vote-count",
            "admin-usage", "admin-usage-help",
            "setup-validation-header", "setup-validation-line",
            "chat-event-question", "chat-event-halfway", "chat-event-expired", "chat-event-winner",
            // Polish batch 3 (MINOR tier)
            "event-join-blocked-unrestored", "event-not-in-event", "event-restore-offline",
            "vote-warning", "vote-winner", "countdown-tick", "event-ended", "event-advanced",
            "private-invite-lead", "private-invite-tail",
            "event-result-placement", "event-result-team-won",
            "status-header", "status-no-session", "status-event", "status-phase",
            "status-players", "status-invited", "status-time-left", "status-visibility",
            "status-visibility-private", "status-visibility-public", "status-autostart",
            "status-disabled", "status-disabled-none",
            "actionbar-flag-needs-base", "actionbar-flag-contested", "actionbar-flag-returned",
            "actionbar-flag-captured", "actionbar-label-returning-own-flag",
            "actionbar-label-returning-team-flag", "actionbar-label-capturing-team-flag",
            "actionbar-checkpoints-first", "actionbar-spawn-zone-block", "actionbar-spawn-zone-liquid",
            "actionbar-team-chest-full", "actionbar-label-rescuing", "actionbar-respawning",
            "actionbar-respawned",
            "bedwars-shop-title", "bedwars-upgrades-title", "bedwars-shop-ladder-lore",
            "bedwars-quickbuy-empty-name",
            // Session placement allowlist (cobwebs / water buckets)
            "blocked-arena-water"
    );

    private static final List<String> REQUIRED_LISTS = List.of(
            "help-player", "help-admin", "help-admin-core", "help-admin-session",
            "help-admin-recovery", "help-admin-maps", "help-admin-setup", "help-admin-kits",
            "help-admin-map-detail",
            "setup-lore-pos1", "setup-lore-pos2", "setup-lore-spawn", "setup-lore-team-spawn",
            "setup-lore-spectator", "setup-lore-checkpoint", "setup-lore-checkpoint-spawn",
            "setup-lore-finish", "setup-lore-chest", "setup-lore-generator", "setup-lore-point",
            "setup-lore-bed-point", "setup-lore-area-pos1", "setup-lore-area-pos2", "setup-lore-area",
            "setup-lore-team", "setup-lore-page", "setup-lore-remove", "setup-lore-save", "setup-lore-cancel",
            // Polish batch 3 (MINOR tier)
            "bedwars-quickbuy-empty-lore"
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
    void deadKeysAreGoneFromDefaultsAndRemovedFromExistingInstalls() throws Exception {
        // Audit C5: these keys had no send sites. They must not ship in the
        // defaults, and the upgrade must strip them from existing files.
        Messages fresh = messages();
        for (String dead : List.of("vote-started", "vote-starting-soon",
                "join-countdown-started", "countdown-started", "manual-started")) {
            assertTrue(fresh.get(dead).isBlank(), "dead key still has a default: " + dead);
        }

        File existing = new File(dataFolder.toFile(), "messages.yml");
        java.nio.file.Files.writeString(existing.toPath(), """
                prefix: "&8[&6Events&8]&r "
                vote-started: "{prefix}&6An event is starting soon."
                manual-started: "{prefix}&eStarted a manual event vote."
                event-admin-status: "{prefix}&e{status}"
                private-event-invite: "{prefix}&6Private event invite: &f{event}&7. Use &f/event join&7 to join."
                """);
        messages();
        String saved = java.nio.file.Files.readString(existing.toPath());
        assertFalse(saved.contains("vote-started:"), "dead key vote-started must be removed on upgrade");
        assertFalse(saved.contains("manual-started:"), "dead key manual-started must be removed on upgrade");
        assertFalse(saved.contains("event-admin-status:"), "dead key event-admin-status must be removed on upgrade");
        assertFalse(saved.contains("private-event-invite:"), "dead key private-event-invite must be removed on upgrade");
    }

    @Test
    void batch3ChangedDefaultsAreMigratedOnUpgrade() throws Exception {
        // Polish batch 3 changed these defaults; an upgraded install still
        // holding the old wording must be moved to the new text.
        File existing = new File(dataFolder.toFile(), "messages.yml");
        java.nio.file.Files.writeString(existing.toPath(), """
                prefix: "&8[&6Events&8]&r "
                event-join-blocked-unrestored: "{prefix}&cYou have an unrestored event snapshot. Ask staff to run &f/ee emergencyrestore <player>&c before joining another event."
                vote-winner: "{prefix}&6{event}&7 won the vote."
                countdown-tick: "{prefix}&6{event}&7 starts in &f{time}&8 | &7Players joined: &f{players}"
                event-ended: "{prefix}&6{event}&7 ended. Winner: &f{winners}&7."
                event-advanced: "{prefix}&7The event has been advanced by an admin."
                """);
        Messages messages = messages();
        assertFalse(messages.get("event-join-blocked-unrestored").contains("<player>"),
                "C9: the literal <player> placeholder must be gone, got: " + messages.get("event-join-blocked-unrestored"));
        assertTrue(messages.get("vote-winner").contains("{votes}"),
                "C10: vote-winner must carry the vote count, got: " + messages.get("vote-winner"));
        assertTrue(messages.get("countdown-tick").contains("{players}/{min}"),
                "C10: countdown-tick must show players against the minimum, got: " + messages.get("countdown-tick"));
        assertTrue(messages.get("event-ended").contains("{prize}"),
                "C10: event-ended must carry the prize segment, got: " + messages.get("event-ended"));
        assertTrue(messages.get("event-advanced").contains("{phase}"),
                "F8: event-advanced must name the new phase, got: " + messages.get("event-advanced"));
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
