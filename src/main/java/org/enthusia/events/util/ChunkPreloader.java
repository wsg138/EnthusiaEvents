package org.enthusia.events.util;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Loads chunks through Paper's asynchronous chunk API so session work on the
 * main thread never blocks on chunk IO. A synchronous load of a cold chunk
 * that still needs a version upgrade can stall the whole server (defect D1),
 * so region-sized block work in the join/start paths preloads through here
 * and applies its edits once every chunk is ready.
 */
public final class ChunkPreloader {

    private ChunkPreloader() {
    }

    public static long chunkKey(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) | (chunkZ & 0xFFFF_FFFFL);
    }

    public static int chunkX(long chunkKey) {
        return (int) (chunkKey >> 32);
    }

    public static int chunkZ(long chunkKey) {
        return (int) chunkKey;
    }

    /** Chunk keys covering the given inclusive block-coordinate rectangle. */
    public static Set<Long> regionChunks(int minBlockX, int maxBlockX, int minBlockZ, int maxBlockZ) {
        Set<Long> keys = new LinkedHashSet<>();
        for (int chunkX = minBlockX >> 4; chunkX <= maxBlockX >> 4; chunkX++) {
            for (int chunkZ = minBlockZ >> 4; chunkZ <= maxBlockZ >> 4; chunkZ++) {
                keys.add(chunkKey(chunkX, chunkZ));
            }
        }
        return keys;
    }

    /**
     * Runs {@code action} on the main thread once every listed chunk is loaded.
     * If any chunk fails to load, the action is skipped and a warning is logged
     * instead of blocking or running against partially loaded terrain.
     */
    public static void runWhenLoaded(JavaPlugin plugin, World world, Collection<Long> chunkKeys,
                                     String description, Runnable action) {
        runWhenLoaded(plugin, world, chunkKeys, description, action, () -> {
        });
    }

    /**
     * As {@link #runWhenLoaded(JavaPlugin, World, Collection, String, Runnable)},
     * but {@code onFailure} also runs on the main thread when any chunk fails
     * to load, so callers with a staff member waiting can tell them the work
     * was skipped instead of leaving them guessing.
     */
    public static void runWhenLoaded(JavaPlugin plugin, World world, Collection<Long> chunkKeys,
                                     String description, Runnable action, Runnable onFailure) {
        if (world == null || chunkKeys == null || chunkKeys.isEmpty()) {
            action.run();
            return;
        }
        List<CompletableFuture<Chunk>> futures = new ArrayList<>(chunkKeys.size());
        for (long key : chunkKeys) {
            futures.add(world.getChunkAtAsync(chunkX(key), chunkZ(key), true));
        }
        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).whenComplete((ignored, throwable) ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (throwable != null) {
                        plugin.getLogger().warning("Could not load chunks for " + description + " in world "
                                + world.getName() + ": " + throwable.getMessage());
                        onFailure.run();
                        return;
                    }
                    action.run();
                }));
    }
}
