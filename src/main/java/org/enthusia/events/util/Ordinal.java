package org.enthusia.events.util;

/** English ordinal labels for placements: 1st, 2nd, 3rd, 4th, ... */
public final class Ordinal {

    private Ordinal() {
    }

    public static String of(int value) {
        int lastTwo = Math.abs(value % 100);
        if (lastTwo >= 11 && lastTwo <= 13) {
            return value + "th";
        }
        return switch (Math.abs(value % 10)) {
            case 1 -> value + "st";
            case 2 -> value + "nd";
            case 3 -> value + "rd";
            default -> value + "th";
        };
    }
}
