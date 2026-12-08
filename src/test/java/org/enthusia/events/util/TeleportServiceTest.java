package org.enthusia.events.util;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression coverage for defect D1: TeleportService used to load the target
 * chunk synchronously on the main thread, which deadlocked the whole server
 * when the chunk still needed a version upgrade. The teleport must now wait
 * for Paper's async chunk load and never touch the synchronous chunk API.
 */
class TeleportServiceTest {

    @Test
    void teleportWaitsForAsyncChunkLoadInsteadOfLoadingSynchronously() {
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("TeleportServiceTest"));
        Player player = mock(Player.class);
        World world = mock(World.class);
        Chunk chunk = mock(Chunk.class);
        when(world.getName()).thenReturn("ee_waiting_hub");
        when(world.getUID()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);
        when(player.isInsideVehicle()).thenReturn(false);
        when(player.getWorld()).thenReturn(world);
        when(player.getName()).thenReturn("Tester");
        CompletableFuture<Chunk> chunkFuture = new CompletableFuture<>();
        // The D1 reproduction stalled on chunk (3,-7) of the waiting hub.
        when(world.getChunkAtAsync(3, -7, true)).thenReturn(chunkFuture);
        when(player.teleportAsync(any(Location.class))).thenReturn(CompletableFuture.completedFuture(true));
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(scheduler.runTaskLater(any(), any(Runnable.class), anyLong())).thenReturn(mock(BukkitTask.class));

        Location target = new Location(world, 56.5D, 64.0D, -100.5D);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);
            bukkit.when(() -> Bukkit.getWorld("ee_waiting_hub")).thenReturn(world);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);

            CompletableFuture<Boolean> result = TeleportService.teleport(plugin, player, target, "test join");

            verify(world, never()).getChunkAt(anyInt(), anyInt());
            assertFalse(result.isDone(), "teleport must stay pending while the chunk loads asynchronously");

            chunkFuture.complete(chunk);

            assertTrue(result.join(), "teleport should succeed once the chunk is ready");
            verify(chunk).addPluginChunkTicket(plugin);
            verify(player).teleportAsync(any(Location.class));
        }
    }

    @Test
    void teleportFailsCleanlyWhenAsyncChunkLoadFails() {
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("TeleportServiceTest"));
        Player player = mock(Player.class);
        World world = mock(World.class);
        when(world.getName()).thenReturn("ee_waiting_hub");
        when(world.getUID()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);
        when(player.isInsideVehicle()).thenReturn(false);
        when(player.getWorld()).thenReturn(world);
        when(player.getName()).thenReturn("Tester");
        CompletableFuture<Chunk> chunkFuture = new CompletableFuture<>();
        when(world.getChunkAtAsync(3, -7, true)).thenReturn(chunkFuture);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);

        Location target = new Location(world, 56.5D, 64.0D, -100.5D);

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);
            bukkit.when(() -> Bukkit.getWorld("ee_waiting_hub")).thenReturn(world);
            bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);

            CompletableFuture<Boolean> result = TeleportService.teleport(plugin, player, target, "test join");
            chunkFuture.completeExceptionally(new IllegalStateException("chunk load failed"));

            assertFalse(result.join(), "teleport must report failure when the chunk cannot be loaded");
            verify(player, never()).teleportAsync(any(Location.class));
        }
    }
}
