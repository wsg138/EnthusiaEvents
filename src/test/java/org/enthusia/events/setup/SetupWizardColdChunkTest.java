package org.enthusia.events.setup;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitScheduler;
import org.enthusia.events.EnthusiaEventsPlugin;
import org.enthusia.events.config.Messages;
import org.enthusia.events.event.CuboidRegion;
import org.enthusia.events.event.EventMap;
import org.enthusia.events.event.EventType;
import org.enthusia.events.event.MapSetupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F-T2: opening the setup palette on a cold world must never touch a
 * block in an unloaded chunk on the main thread (the old markExistingSetup
 * read each marked block's data synchronously and wedged the server on
 * chunks still needing a version upgrade). Cold markers are deferred to
 * Paper's async chunk load and applied when their chunk arrives.
 */
class SetupWizardColdChunkTest {

    @TempDir
    private Path dataFolder;

    private EnthusiaEventsPlugin plugin;
    private Messages messages;
    private World world;
    private Block block;
    private Player player;
    private UUID uuid;
    private BukkitScheduler scheduler;
    private Location lastBlockLocation;
    private final Map<String, CompletableFuture<Chunk>> chunkFutures = new HashMap<>();

    @BeforeEach
    void setUp() {
        plugin = mock(EnthusiaEventsPlugin.class);
        when(plugin.getDataFolder()).thenReturn(dataFolder.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getLogger("wizard-cold-chunk-test"));
        when(plugin.getName()).thenReturn("EnthusiaEvents");
        when(plugin.namespace()).thenReturn("enthusiaevents");
        messages = mock(Messages.class);
        when(plugin.messages()).thenReturn(messages);
        Server server = mock(Server.class);
        when(plugin.getServer()).thenReturn(server);
        scheduler = mock(BukkitScheduler.class);
        when(server.getScheduler()).thenReturn(scheduler);
        when(scheduler.runTask(any(), any(Runnable.class))).thenAnswer(invocation -> {
            invocation.getArgument(1, Runnable.class).run();
            return null;
        });
        world = mock(World.class);
        when(world.getName()).thenReturn("events-horse-race");
        when(world.getUID()).thenReturn(UUID.randomUUID());
        // Cold world: nothing is loaded, and async loads stay pending
        // until the test completes them.
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(false);
        when(world.getChunkAtAsync(anyInt(), anyInt(), anyBoolean())).thenAnswer(invocation -> {
            int chunkX = invocation.getArgument(0);
            int chunkZ = invocation.getArgument(1);
            return chunkFutures.computeIfAbsent(chunkX + "," + chunkZ, ignored -> new CompletableFuture<>());
        });
        BlockData original = mock(BlockData.class);
        when(original.clone()).thenReturn(original);
        when(original.getAsString()).thenReturn("minecraft:grass_block");
        block = mock(Block.class);
        when(block.getBlockData()).thenReturn(original);
        when(block.getLocation()).thenAnswer(invocation -> lastBlockLocation);
        when(world.getBlockAt(any(Location.class))).thenAnswer(invocation -> {
            lastBlockLocation = invocation.getArgument(0);
            return block;
        });
        uuid = UUID.randomUUID();
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getName()).thenReturn("Staff");
        when(player.isOnline()).thenReturn(true);
    }

    private SetupWizard coldWizard(MockedStatic<Bukkit> bukkit, EventMap map) throws Exception {
        bukkit.when(() -> Bukkit.getWorld(anyString())).thenReturn(world);
        bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
        MapSetupService mapSetupService = mock(MapSetupService.class);
        SetupWizard wizard = new SetupWizard(plugin, mapSetupService);
        Field sessions = SetupWizard.class.getDeclaredField("sessions");
        sessions.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<UUID, SetupSession> sessionMap = (Map<UUID, SetupSession>) sessions.get(wizard);
        sessionMap.put(uuid, new SetupSession(EventType.HORSE_RACE, "horse_race", null, ""));
        Method markExisting = SetupWizard.class.getDeclaredMethod("markExistingSetup", Player.class, EventMap.class);
        markExisting.setAccessible(true);
        markExisting.invoke(wizard, player, map);
        return wizard;
    }

    private EventMap horseMap() {
        EventMap map = new EventMap(EventType.HORSE_RACE, "horse_race");
        map.worldName("events-horse-race");
        map.region(new CuboidRegion("events-horse-race", 0, 64, 0, 16, 70, 16));
        map.spawns().put("spawn-1", new Location(world, 8, 65, 8));
        return map;
    }

    @SuppressWarnings("unchecked")
    private Map<UUID, List<Location>> visualMarkers(SetupWizard wizard) throws Exception {
        Field visuals = SetupWizard.class.getDeclaredField("visualOnlyMarkers");
        visuals.setAccessible(true);
        return (Map<UUID, List<Location>>) visuals.get(wizard);
    }

    @Test
    void coldPaletteOpenTouchesNoBlockAndDefersToAsyncLoad() throws Exception {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            SetupWizard wizard = coldWizard(bukkit, horseMap());

            // The wedge repro: no block was read or written synchronously,
            // and each cold chunk got exactly one async load request.
            verify(block, never()).getBlockData();
            verify(block, never()).setType(any(), anyBoolean());
            verify(world).getChunkAtAsync(0, 0, true);
            verify(world).getChunkAtAsync(1, 1, true);

            // When the chunks arrive (and read as loaded), the markers are
            // applied with the same materials as the warm path.
            when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
            chunkFutures.get("0,0").complete(mock(Chunk.class));
            chunkFutures.get("1,1").complete(mock(Chunk.class));

            verify(block).setType(Material.LIME_WOOL, false);
            verify(block).setType(Material.DIAMOND_BLOCK, false);
            verify(block).setType(Material.RED_WOOL, false);
            assertEquals(3, visualMarkers(wizard).get(uuid).size());
        }
    }

    @Test
    void failedChunkLoadSkipsItsMarkersAndTellsStaff() throws Exception {
        EventMap map = new EventMap(EventType.HORSE_RACE, "horse_race");
        map.worldName("events-horse-race");
        map.spawns().put("spawn-1", new Location(world, 8, 65, 8));
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            coldWizard(bukkit, map);

            chunkFutures.get("0,0").completeExceptionally(new IllegalStateException("boom"));

            verify(block, never()).setType(any(), anyBoolean());
            verify(messages).send(eq(player), eq("setup-markers-skipped"), any());
        }
    }

    @Test
    void markersArrivingAfterSessionEndedAreDropped() throws Exception {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            SetupWizard wizard = coldWizard(bukkit, horseMap());
            Field sessions = SetupWizard.class.getDeclaredField("sessions");
            sessions.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<UUID, SetupSession> sessionMap = (Map<UUID, SetupSession>) sessions.get(wizard);
            sessionMap.remove(uuid);

            when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
            chunkFutures.get("0,0").complete(mock(Chunk.class));

            verify(block, never()).setType(any(), anyBoolean());
        }
    }
}
