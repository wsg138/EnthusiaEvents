package org.enthusia.events.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GuiStyleTest {

    @Test
    void centeredStartCentresShortRows() {
        // Row starting at slot 9 (second row of a chest GUI).
        assertEquals(11, GuiStyle.centeredStart(9, 5));
        assertEquals(13, GuiStyle.centeredStart(9, 1));
        assertEquals(12, GuiStyle.centeredStart(9, 3));
        assertEquals(9, GuiStyle.centeredStart(9, 9));
        assertEquals(9, GuiStyle.centeredStart(9, 12));
        assertEquals(9, GuiStyle.centeredStart(9, 0));
    }

    @Test
    void pageCountAndClamp() {
        assertEquals(1, GuiStyle.pageCount(0, 21));
        assertEquals(1, GuiStyle.pageCount(21, 21));
        assertEquals(2, GuiStyle.pageCount(22, 21));
        assertEquals(2, GuiStyle.pageCount(24, 21));
        assertEquals(3, GuiStyle.pageCount(43, 21));
        assertEquals(1, GuiStyle.clampPage(0, 24, 21));
        assertEquals(2, GuiStyle.clampPage(99, 24, 21));
        assertEquals(1, GuiStyle.clampPage(1, 0, 21));
    }

    @Test
    void formatDurationReadsNaturally() {
        assertEquals("10 minutes", GuiStyle.formatDuration(600));
        assertEquals("1 minute", GuiStyle.formatDuration(60));
        assertEquals("20 minutes", GuiStyle.formatDuration(1200));
        assertEquals("1m 30s", GuiStyle.formatDuration(90));
        assertEquals("45 seconds", GuiStyle.formatDuration(45));
        assertEquals("1 second", GuiStyle.formatDuration(1));
        assertEquals("0 seconds", GuiStyle.formatDuration(0));
    }
}
