package org.enthusia.events.setup;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerQuitEvent;
import org.enthusia.events.EnthusiaEventsPlugin;
import org.enthusia.events.event.EventMap;
import org.enthusia.events.event.EventType;
import org.enthusia.events.event.MapSetupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * D-A1 exit paths: quit, save and cancel must all restore the real blocks
 * the wizard replaced with markers, and the quit event must reach the
 * wizard. (The crash path is covered by SetupMarkerTrackerTest's startup
 * reconciliation test.)
 */
class SetupWizardMarkerExitTest {

    @TempDir
    private Path dataFolder;

    private EnthusiaEventsPlugin plugin;
    private MapSetupService mapSetupService;
    private World world;
    private Block block;
    private BlockData bedData;
    private Location location;
    private Player player;
    private UUID uuid;
    private SetupWizard wizard;

    @BeforeEach
    void setUp() throws Exception {
        plugin = mock(EnthusiaEventsPlugin.class);
        when(plugin.getDataFolder()).thenReturn(dataFolder.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getLogger("wizard-marker-exit-test"));
        when(plugin.getName()).thenReturn("EnthusiaEvents");
        when(plugin.namespace()).thenReturn("enthusiaevents");
        mapSetupService = mock(MapSetupService.class);
        world = mock(World.class);
        when(world.getName()).thenReturn("Events-Bedwars");
        when(world.getUID()).thenReturn(UUID.randomUUID());
        bedData = mock(BlockData.class);
        when(bedData.clone()).thenReturn(bedData);
        when(bedData.getAsString()).thenReturn("minecraft:red_bed[facing=north,occupied=false,part=foot]");
        location = new Location(world, 266, 49, -87);
        block = mock(Block.class);
        when(block.getLocation()).thenReturn(location);
        when(block.getBlockData()).thenReturn(bedData);
        when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenReturn(block);
        when(world.getBlockAt(org.mockito.ArgumentMatchers.any(Location.class))).thenReturn(block);
        // Warm-chunk default: the F-T2 guards only engage when this is false.
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        uuid = UUID.randomUUID();
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(uuid);
        wizard = new SetupWizard(plugin, mapSetupService);
    }

    /** Marks the bed block through the wizard and registers it as this player's visual marker. */
    private void markBedAsVisualMarker() throws Exception {
        Method mark = SetupWizard.class.getDeclaredMethod("mark", Block.class, Material.class, int.class);
        mark.setAccessible(true);
        mark.invoke(wizard, block, Material.BEACON, 75);
        Field visuals = SetupWizard.class.getDeclaredField("visualOnlyMarkers");
        visuals.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<UUID, List<Location>> visualOnlyMarkers = (Map<UUID, List<Location>>) visuals.get(wizard);
        visualOnlyMarkers.computeIfAbsent(uuid, ignored -> new ArrayList<>()).add(location.clone());
    }

    private void seedSession() throws Exception {
        Field sessions = SetupWizard.class.getDeclaredField("sessions");
        sessions.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<UUID, SetupSession> sessionMap = (Map<UUID, SetupSession>) sessions.get(wizard);
        sessionMap.put(uuid, new SetupSession(EventType.BEDWARS, "bedwars", null, ""));
        EventMap map = new EventMap(EventType.BEDWARS, "bedwars");
        when(mapSetupService.find(EventType.BEDWARS, "bedwars")).thenReturn(Optional.of(map));
        when(mapSetupService.validate(map)).thenReturn(List.of());
    }

    @Test
    void quitPathRevertsMarkedBlocks() throws Exception {
        markBedAsVisualMarker();

        wizard.handleQuit(player);

        verify(block).setBlockData(bedData, false);
    }

    @Test
    void quitEventReachesWizard() {
        SetupWizard wizardMock = mock(SetupWizard.class);
        PlayerQuitEvent event = mock(PlayerQuitEvent.class);
        when(event.getPlayer()).thenReturn(player);

        new SetupListener(wizardMock).onQuit(event);

        verify(wizardMock).handleQuit(player);
    }

    @Test
    void savePathStillRevertsMarkedBlocks() throws Exception {
        markBedAsVisualMarker();
        seedSession();

        assertTrue(wizard.saveAndClose(player));

        verify(block).setBlockData(bedData, false);
    }

    @Test
    void cancelPathStillRevertsMarkedBlocks() throws Exception {
        markBedAsVisualMarker();
        seedSession();

        assertTrue(wizard.cancel(player));

        verify(block).setBlockData(bedData, false);
    }
}
