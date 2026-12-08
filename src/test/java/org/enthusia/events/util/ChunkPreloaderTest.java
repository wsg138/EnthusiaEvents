package org.enthusia.events.util;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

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

    @Test
    void runWhenLoadedRunsActionAfterAsyncLoadCompletes() {
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("chunk-preloader-test"));
        World world = mock(World.class);
        when(world.getName()).thenReturn("events-horse-race");
        CompletableFuture<Chunk> future = new CompletableFuture<>();
        when(world.getChunkAtAsync(anyInt(), anyInt(), anyBoolean())).thenReturn(future);
        AtomicBoolean ran = new AtomicBoolean();
        AtomicBoolean failed = new AtomicBoolean();

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            stubImmediateScheduler(bukkit);
            ChunkPreloader.runWhenLoaded(plugin, world, List.of(ChunkPreloader.chunkKey(-12, 28)),
                    "test load", () -> ran.set(true), () -> failed.set(true));
            assertFalse(ran.get(), "action must wait for the async chunk load");

            future.complete(mock(Chunk.class));

            assertTrue(ran.get());
            assertFalse(failed.get());
        }
    }

    @Test
    void runWhenLoadedSkipsActionAndRunsFailureCallbackWhenLoadFails() {
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("chunk-preloader-test"));
        World world = mock(World.class);
        when(world.getName()).thenReturn("events-horse-race");
        CompletableFuture<Chunk> future = new CompletableFuture<>();
        when(world.getChunkAtAsync(anyInt(), anyInt(), anyBoolean())).thenReturn(future);
        AtomicBoolean ran = new AtomicBoolean();
        AtomicBoolean failed = new AtomicBoolean();

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            stubImmediateScheduler(bukkit);
            ChunkPreloader.runWhenLoaded(plugin, world, List.of(ChunkPreloader.chunkKey(-12, 28)),
                    "test load", () -> ran.set(true), () -> failed.set(true));

            future.completeExceptionally(new IllegalStateException("boom"));

            assertFalse(ran.get(), "a failed chunk load must skip the action, not run it partially");
            assertTrue(failed.get(), "the failure callback lets the caller tell staff the work was skipped");
        }
    }

    private static void stubImmediateScheduler(MockedStatic<Bukkit> bukkit) {
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(scheduler.runTask(any(), any(Runnable.class))).thenAnswer(invocation -> {
            invocation.getArgument(1, Runnable.class).run();
            return null;
        });
        bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
    }
}
