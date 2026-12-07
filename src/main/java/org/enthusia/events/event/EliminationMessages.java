package org.enthusia.events.event;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Maps the internal elimination reason codes used by gameplay code to the
 * player-facing message keys in messages.yml, so players read a sentence
 * instead of a developer reason string.
 */
public final class EliminationMessages {

    private static final Pattern ROUNDS_PATTERN = Pattern.compile("after (\\d+) rounds?");

    private EliminationMessages() {
    }

    public record Resolution(String reasonKey, Map<String, String> placeholders) {
    }

    public static Resolution resolve(String reason) {
        String raw = reason == null ? "" : reason.trim();
        switch (raw.toLowerCase(Locale.ROOT)) {
            case "died":
                return new Resolution("elimination-reason-died", Map.of());
            case "final death":
                return new Resolution("elimination-reason-final-death", Map.of());
            case "fell out of the arena":
                return new Resolution("elimination-reason-fell", Map.of());
            case "moved on red light":
                return new Resolution("elimination-reason-red-light", Map.of());
            case "held the hot potato too long":
                return new Resolution("elimination-reason-hot-potato", Map.of());
            case "stood on the wrong color":
                return new Resolution("elimination-reason-wrong-color", Map.of());
            default:
                Matcher rounds = ROUNDS_PATTERN.matcher(raw.toLowerCase(Locale.ROOT));
                if (rounds.matches()) {
                    return new Resolution("elimination-reason-rounds", Map.of("rounds", rounds.group(1)));
                }
                return new Resolution("elimination-reason-generic", Map.of("reason", raw));
        }
    }
}
