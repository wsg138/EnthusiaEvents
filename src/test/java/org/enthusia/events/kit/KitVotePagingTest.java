package org.enthusia.events.kit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KitVotePagingTest {

    @Test
    void nineOrFewerKitsFitOnePage() {
        assertEquals(9, KitVoteListener.kitsPerPage(3));
        assertEquals(9, KitVoteListener.kitsPerPage(9));
        assertEquals(1, KitVoteListener.pageCount(9));
    }

    @Test
    void beyondNineKitsReserveTheLastSlotForPaging() {
        assertEquals(8, KitVoteListener.kitsPerPage(10));
        assertEquals(2, KitVoteListener.pageCount(10));
        assertEquals(2, KitVoteListener.pageCount(16));
        assertEquals(3, KitVoteListener.pageCount(17));
        // Every kit is reachable: pages * per-page covers the kit count.
        for (int kits = 10; kits <= 40; kits++) {
            int covered = KitVoteListener.pageCount(kits) * KitVoteListener.kitsPerPage(kits);
            org.junit.jupiter.api.Assertions.assertTrue(covered >= kits, "kits=" + kits);
        }
    }
}
