package org.enthusia.events.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OrdinalTest {

    @Test
    void basicOrdinals() {
        assertEquals("1st", Ordinal.of(1));
        assertEquals("2nd", Ordinal.of(2));
        assertEquals("3rd", Ordinal.of(3));
        assertEquals("4th", Ordinal.of(4));
        assertEquals("9th", Ordinal.of(9));
        assertEquals("10th", Ordinal.of(10));
    }

    @Test
    void teensAlwaysTakeTh() {
        assertEquals("11th", Ordinal.of(11));
        assertEquals("12th", Ordinal.of(12));
        assertEquals("13th", Ordinal.of(13));
        assertEquals("111th", Ordinal.of(111));
        assertEquals("112th", Ordinal.of(112));
        assertEquals("113th", Ordinal.of(113));
    }

    @Test
    void largerNumbersUseTheirLastDigit() {
        assertEquals("21st", Ordinal.of(21));
        assertEquals("22nd", Ordinal.of(22));
        assertEquals("23rd", Ordinal.of(23));
        assertEquals("24th", Ordinal.of(24));
        assertEquals("101st", Ordinal.of(101));
    }
}
