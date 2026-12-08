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
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * FIX-4: a map whose world folder is missing must fail validation, so a
 * start can never make Bukkit silently generate an empty world (the
 * Runner finding). Covers the loaded-world shortcut, the legacy container
 * layout, and the current Paper dimension layout.
 */
class MapSetupServiceWorldExistsTest {

    @TempDir
    private Path container;

    private EnthusiaEventsPlugin plugin;
    private World mainWorld;

    @BeforeEach
    void setUp() throws IOException {
        plugin = mock(EnthusiaEventsPlugin.class);
        Path dataFolder = Files.createDirectories(container.resolve("plugin-data"));
        when(plugin.getDataFolder()).thenReturn(dataFolder.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getLogger("world-exists-test"));
        mainWorld = mock(World.class);
        when(mainWorld.getName()).thenReturn("world");
        when(mainWorld.getWorldFolder()).thenReturn(container.resolve("world").toFile());
    }

    private MockedStatic<Bukkit> bukkitOnDisk() {
        MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
        bukkit.when(() -> Bukkit.getWorld(anyString())).thenReturn(null);
        bukkit.when(Bukkit::getWorldContainer).thenReturn(container.toFile());
        bukkit.when(Bukkit::getWorlds).thenReturn(List.of(mainWorld));
        return bukkit;
    }

    @Test
    void loadedWorldCountsAsExisting() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld(anyString())).thenReturn(mainWorld);
            assertTrue(MapSetupService.worldExistsOnDisk("ee_runner_pr15"));
        }
    }

    @Test
    void legacyContainerFolderCountsAsExisting() throws IOException {
        Files.createDirectories(container.resolve("Events-Runner"));
        try (MockedStatic<Bukkit> ignored = bukkitOnDisk()) {
            assertTrue(MapSetupService.worldExistsOnDisk("Events-Runner"));
        }
    }

    @Test
    void paperDimensionFolderCountsAsExisting() throws IOException {
        Files.createDirectories(container.resolve("world").resolve("dimensions")
                .resolve("minecraft").resolve("events-runner"));
        try (MockedStatic<Bukkit> ignored = bukkitOnDisk()) {
            assertTrue(MapSetupService.worldExistsOnDisk("Events-Runner"));
        }
    }

    @Test
    void missingWorldFailsValidationAndUsability() {
        try (MockedStatic<Bukkit> ignored = bukkitOnDisk()) {
            MapSetupService service = new MapSetupService(plugin);
            EventMap map = service.create(EventType.RUNNER, "arena", "ee_runner_pr15");
            assertTrue(service.validate(map).stream()
                    .anyMatch(error -> error.contains("does not exist on the server")),
                    () -> "expected a missing-world validation error, got: " + service.validate(map));
            assertFalse(service.usableMapsFor(EventType.RUNNER).contains(map));
        }
    }

    @Test
    void worldMissingAtBootStaysMissingAfterTheFolderAppears() throws IOException {
        // The second check's live finding: loading map data creates the
        // missing world as empty terrain, so by start time the folder
        // exists. The boot-time record must keep the map unusable anyway.
        Path mapsDir = Files.createDirectories(container.resolve("plugin-data").resolve("maps"));
        Files.writeString(mapsDir.resolve("maps.yml"), """
                events:
                  RUNNER:
                    arena:
                      world: ee_runner_pr15
                """);
        try (MockedStatic<Bukkit> ignored = bukkitOnDisk()) {
            MapSetupService service = new MapSetupService(plugin);
            EventMap map = service.find(EventType.RUNNER, "arena").orElseThrow();
            // Simulate the boot-time regeneration of the empty world folder.
            Files.createDirectories(container.resolve("world").resolve("dimensions")
                    .resolve("minecraft").resolve("ee_runner_pr15"));
            assertTrue(MapSetupService.worldExistsOnDisk("ee_runner_pr15"),
                    "the regenerated folder should now exist on disk");
            assertTrue(service.validate(map).stream()
                    .anyMatch(error -> error.contains("does not exist on the server")),
                    () -> "boot-missing world must stay invalid, got: " + service.validate(map));
            assertFalse(service.usableMapsFor(EventType.RUNNER).contains(map));
        }
    }

    @Test
    void existingWorldPassesTheWorldCheck() throws IOException {
        Files.createDirectories(container.resolve("world").resolve("dimensions")
                .resolve("minecraft").resolve("ee_runner_pr15"));
        try (MockedStatic<Bukkit> ignored = bukkitOnDisk()) {
            MapSetupService service = new MapSetupService(plugin);
            EventMap map = service.create(EventType.RUNNER, "arena", "ee_runner_pr15");
            assertTrue(service.validate(map).stream()
                    .noneMatch(error -> error.contains("does not exist on the server")),
                    () -> "world exists on disk, got: " + service.validate(map));
        }
    }
}
