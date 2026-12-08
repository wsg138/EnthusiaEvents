package org.enthusia.events.event;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.enthusia.events.EnthusiaEventsPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * F-T1: {@code /ee map clear <RACE> <map> checkpoints} must remove the
 * checkpoints race gameplay actually reads. Horse Race stores them only
 * as {@code checkpoint-*} areas, Boat/Elytra races also read
 * {@code ring-*}/{@code cp*} areas, and the clear must stay scoped to
 * checkpoint data.
 */
class MapSetupServiceClearCheckpointsTest {

    private static final String MAP_YML = """
            events:
              HORSE_RACE:
                horse_race:
                  world: Events-Horse
                  spectator-spawn: Events-Horse,1.5,64.0,1.5,0.0,0.0
                  spawns:
                    team-1-spawn: Events-Horse,2.5,64.0,2.5,0.0,0.0
                  checkpoints:
                    cp1: Events-Horse,3.5,64.0,3.5,0.0,0.0
                    finish-1: Events-Horse,4.5,64.0,4.5,0.0,0.0
                  checkpoint-blocks:
                    cp1:
                      '0': Events-Horse,5.0,64.0,5.0,0.0,0.0
                      '1': Events-Horse,6.0,64.0,6.0,0.0,0.0
                  points:
                    checkpoint-spawn-1: Events-Horse,7.5,64.0,7.5,0.0,0.0
                    checkpoint-spawn-2: Events-Horse,8.5,64.0,8.5,0.0,0.0
                    heal-pool-1: Events-Horse,9.5,64.0,9.5,0.0,0.0
                  areas:
                    checkpoint-1:
                      world: Events-Horse
                      min-x: 10.0
                      min-y: 60.0
                      min-z: 10.0
                      max-x: 12.0
                      max-y: 70.0
                      max-z: 12.0
                    checkpoint-2:
                      world: Events-Horse
                      min-x: 20.0
                      min-y: 60.0
                      min-z: 20.0
                      max-x: 22.0
                      max-y: 70.0
                      max-z: 22.0
                    checkpoint-3:
                      world: Events-Horse
                      min-x: 30.0
                      min-y: 60.0
                      min-z: 30.0
                      max-x: 32.0
                      max-y: 70.0
                      max-z: 32.0
                    release-wall:
                      world: Events-Horse
                      min-x: 40.0
                      min-y: 60.0
                      min-z: 40.0
                      max-x: 42.0
                      max-y: 70.0
                      max-z: 42.0
              ELYTRA_RACE:
                elytra_only_areas:
                  world: Events-Elytra
                  spectator-spawn: Events-Elytra,1.5,64.0,1.5,0.0,0.0
                  spawns:
                    start: Events-Elytra,2.5,64.0,2.5,0.0,0.0
                  areas:
                    checkpoint-1:
                      world: Events-Elytra
                      min-x: 10.0
                      min-y: 60.0
                      min-z: 10.0
                      max-x: 12.0
                      max-y: 70.0
                      max-z: 12.0
                    ring-2:
                      world: Events-Elytra
                      min-x: 20.0
                      min-y: 60.0
                      min-z: 20.0
                      max-x: 22.0
                      max-y: 70.0
                      max-z: 22.0
                    cp3:
                      world: Events-Elytra
                      min-x: 30.0
                      min-y: 60.0
                      min-z: 30.0
                      max-x: 32.0
                      max-y: 70.0
                      max-z: 32.0
                    finish-line:
                      world: Events-Elytra
                      min-x: 40.0
                      min-y: 60.0
                      min-z: 40.0
                      max-x: 42.0
                      max-y: 70.0
                      max-z: 42.0
              CAPTURE_PLAYERS:
                capture:
                  world: Events-Capture
                  spectator-spawn: Events-Capture,1.5,64.0,1.5,0.0,0.0
                  spawns:
                    team-1-spawn: Events-Capture,2.5,64.0,2.5,0.0,0.0
                  areas:
                    capture-zone-1:
                      world: Events-Capture
                      min-x: 10.0
                      min-y: 60.0
                      min-z: 10.0
                      max-x: 12.0
                      max-y: 70.0
                      max-z: 12.0
                    jail-zone-1:
                      world: Events-Capture
                      min-x: 20.0
                      min-y: 60.0
                      min-z: 20.0
                      max-x: 22.0
                      max-y: 70.0
                      max-z: 22.0
                    free-zone-1:
                      world: Events-Capture
                      min-x: 30.0
                      min-y: 60.0
                      min-z: 30.0
                      max-x: 32.0
                      max-y: 70.0
                      max-z: 32.0
            """;

    @TempDir
    private Path dataFolder;

    private EnthusiaEventsPlugin plugin;
    private World world;

    @BeforeEach
    void setUp() throws IOException {
        Files.createDirectories(dataFolder.resolve("maps"));
        Files.writeString(dataFolder.resolve("maps").resolve("maps.yml"), MAP_YML);
        plugin = mock(EnthusiaEventsPlugin.class);
        when(plugin.getDataFolder()).thenReturn(dataFolder.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getLogger("clear-checkpoints-test"));
        world = mock(World.class);
        when(world.getName()).thenReturn("Events-Horse");
    }

    private MapSetupService newService(MockedStatic<Bukkit> bukkit) {
        bukkit.when(() -> Bukkit.getWorld(anyString())).thenReturn(world);
        bukkit.when(Bukkit::getWorldContainer).thenReturn(dataFolder.toFile());
        return new MapSetupService(plugin);
    }

    @Test
    void clearCheckpointsRemovesAreaCheckpointsAndCountsEverythingRemoved() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            MapSetupService service = newService(bukkit);
            EventMap map = service.find(EventType.HORSE_RACE, "horse_race").orElseThrow();

            int removed = service.clearMapSection(map, "checkpoints");

            // 1 point checkpoint (cp1) + 2 checkpoint blocks + 2 checkpoint
            // respawn points + 3 checkpoint areas.
            assertEquals(8, removed);
            assertTrue(map.areas().keySet().stream().noneMatch(key -> key.startsWith("checkpoint-")),
                    "checkpoint areas must be gone: " + map.areas().keySet());
            assertEquals(java.util.Set.of("finish-1"), map.checkpoints().keySet(),
                    "finish checkpoints survive a checkpoints clear");
            assertTrue(map.checkpointBlocks().isEmpty());
            assertTrue(map.points().keySet().stream().noneMatch(key -> key.startsWith("checkpoint-spawn-")));
        }
    }

    @Test
    void clearCheckpointsKeepsNonCheckpointAreasSpawnsAndPoints() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            MapSetupService service = newService(bukkit);
            EventMap map = service.find(EventType.HORSE_RACE, "horse_race").orElseThrow();

            service.clearMapSection(map, "checkpoints");

            assertTrue(map.areas().containsKey("release-wall"), "release wall is not a checkpoint");
            assertEquals(1, map.spawns().size(), "spawns survive");
            assertTrue(map.points().containsKey("heal-pool-1"), "non-checkpoint points survive");
            assertTrue(map.spectatorSpawn() != null, "spectator spawn survives");
        }
    }

    @Test
    void mapWhoseCheckpointsLiveOnlyInAreasClearsToZero() throws IOException {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            MapSetupService service = newService(bukkit);
            EventMap map = service.find(EventType.ELYTRA_RACE, "elytra_only_areas").orElseThrow();

            int removed = service.clearMapSection(map, "checkpoints");

            assertEquals(3, removed, "checkpoint-1, ring-2 and cp3 areas are all race checkpoints");
            assertEquals(java.util.Set.of("finish-line"), map.areas().keySet(),
                    "only the non-checkpoint finish-line area survives");
            // The clear must be persisted, scoped to this map's section.
            org.bukkit.configuration.file.YamlConfiguration saved = org.bukkit.configuration.file.YamlConfiguration
                    .loadConfiguration(dataFolder.resolve("maps").resolve("maps.yml").toFile());
            var savedAreas = saved.getConfigurationSection("events.ELYTRA_RACE.elytra_only_areas.areas");
            assertTrue(savedAreas != null && savedAreas.getKeys(false).equals(java.util.Set.of("finish-line")),
                    "saved areas must be only finish-line, got: "
                            + (savedAreas == null ? null : savedAreas.getKeys(false)));
        }
    }

    @Test
    void clearCheckpointsOnCapturePlayersTouchesNoJailOrCarryAreas() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            MapSetupService service = newService(bukkit);
            EventMap map = service.find(EventType.CAPTURE_PLAYERS, "capture").orElseThrow();

            int removed = service.clearMapSection(map, "checkpoints");

            assertEquals(0, removed);
            assertEquals(java.util.Set.of("capture-zone-1", "jail-zone-1", "free-zone-1"),
                    map.areas().keySet());
        }
    }
}
