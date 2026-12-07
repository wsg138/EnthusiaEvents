package org.enthusia.events.util;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/** Formats economy amounts the way players expect: no trailing ".0", thousands separated. */
public final class MoneyFormat {

    private static final DecimalFormat FORMAT =
            new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.US));

    private MoneyFormat() {
    }

    public static String format(double amount) {
        return FORMAT.format(amount);
    }
}
