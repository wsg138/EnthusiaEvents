package org.enthusia.events.util;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChunkPreloaderTest {

    @Test
    void chunkKeysRoundTripNegativeCoordinates() {
        long key = ChunkPreloader.chunkKey(3, -7);
        assertEquals(3, ChunkPreloader.chunkX(key));
        assertEquals(-7, ChunkPreloader.chunkZ(key));
        long farKey = ChunkPreloader.chunkKey(-12345, 6789);
        assertEquals(-12345, ChunkPreloader.chunkX(farKey));
        assertEquals(6789, ChunkPreloader.chunkZ(farKey));
    }

    @Test
    void regionChunksCoverEveryChunkInTheRectangle() {
        // Blocks 0..31 on both axes span chunks (0,0), (0,1), (1,0), (1,1).
        Set<Long> keys = ChunkPreloader.regionChunks(0, 31, 0, 31);
        assertEquals(4, keys.size());
        assertTrue(keys.contains(ChunkPreloader.chunkKey(0, 0)));
        assertTrue(keys.contains(ChunkPreloader.chunkKey(1, 1)));
        // A rectangle crossing into negative blocks includes negative chunks.
        Set<Long> negative = ChunkPreloader.regionChunks(-1, 0, -1, 0);
        assertEquals(4, negative.size());
        assertTrue(negative.contains(ChunkPreloader.chunkKey(-1, -1)));
        assertTrue(negative.contains(ChunkPreloader.chunkKey(0, 0)));
    }
}
