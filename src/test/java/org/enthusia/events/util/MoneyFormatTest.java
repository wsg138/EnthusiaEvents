package org.enthusia.events.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MoneyFormatTest {

    @Test
    void wholeAmountsHaveNoTrailingDecimal() {
        assertEquals("150", MoneyFormat.format(150.0D));
        assertEquals("100", MoneyFormat.format(100.0D));
        assertEquals("0", MoneyFormat.format(0.0D));
    }

    @Test
    void thousandsAreSeparated() {
        assertEquals("1,250", MoneyFormat.format(1250.0D));
        assertEquals("1,000,000", MoneyFormat.format(1_000_000.0D));
    }

    @Test
    void fractionalAmountsKeepTheirCents() {
        assertEquals("99.5", MoneyFormat.format(99.5D));
        assertEquals("99.99", MoneyFormat.format(99.99D));
    }
}
