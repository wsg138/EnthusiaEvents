package org.enthusia.events.event;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Bed;
import org.enthusia.events.EnthusiaEventsPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class MapSetupServiceBedMigrationTest {

    private static final String FOOT_DATA = "minecraft:red_bed[facing=north,occupied=false,part=foot]";
    private static final String HEAD_DATA = "minecraft:red_bed[facing=north,occupied=false,part=head]";

    private static final String MAP_YML = """
            events:
              BEDWARS:
                bedwars:
                  world: Events-Bedwars
                  region:
                    world: Events-Bedwars
                    min-x: 189.0
                    min-y: 17.0
                    min-z: -112.0
                    max-x: 342.0
                    max-y: 94.0
                    max-z: 44.0
                  spectator-spawn: Events-Bedwars,267.5,80.0,-30.5,90.0,0.0
                  spawns:
                    team-1-spawn: Events-Bedwars,266.5,48.0,-98.5,180.0,0.0
                  points:
                    bed-1: Events-Bedwars,266.5,50.0,-86.5,-170.0,25.0
                    item-shop-1: Events-Bedwars,272.5,49.0,-100.5,0.0,0.0
                    upgrade-shop-1: Events-Bedwars,261.5,49.0,-99.5,0.0,0.0
                  generators:
                    solo-1:
                      '0': Events-Bedwars,266.0,47.0,-103.0,0.0,0.0
                    diamond:
                      '0': Events-Bedwars,215.0,48.0,-83.0,0.0,0.0
                    emerald:
                      '0': Events-Bedwars,267.0,49.0,-31.0,0.0,0.0
            """;

    @TempDir
    private Path dataFolder;

    private EnthusiaEventsPlugin plugin;
    private World world;
    private Block airBlock;
    private final Map<String, Block> blocks = new HashMap<>();

    @BeforeEach
    void setUp() throws IOException {
        Files.createDirectories(dataFolder.resolve("maps"));
        Files.writeString(mapsFile(), MAP_YML);
        plugin = mock(EnthusiaEventsPlugin.class);
        when(plugin.getDataFolder()).thenReturn(dataFolder.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getLogger("bed-migration-test"));
        world = mock(World.class);
        when(world.getName()).thenReturn("Events-Bedwars");
        airBlock = mock(Block.class);
        when(airBlock.getBlockData()).thenReturn(mock(BlockData.class));
        when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenAnswer(invocation -> blocks.getOrDefault(
                key(invocation.getArgument(0), invocation.getArgument(1), invocation.getArgument(2)), airBlock));
    }

    @Test
    void migratesBedFoundBelowMarker() throws IOException {
        addBed(266, 49, -87, BlockFace.NORTH, FOOT_DATA, HEAD_DATA);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld(anyString())).thenReturn(world);
            MapSetupService service = new MapSetupService(plugin);
            EventMap map = service.find(EventType.BEDWARS, "bedwars").orElseThrow();
            Location migrated = map.points().get("bed-1");
            assertEquals(266, migrated.getBlockX());
            assertEquals(49, migrated.getBlockY());
            assertEquals(-87, migrated.getBlockZ());
            assertEquals(FOOT_DATA, map.pointBlockData().get("bed-1"));
            assertTrue(service.validate(map).isEmpty(), () -> "unexpected validation errors: " + service.validate(map));
            String saved = Files.readString(mapsFile());
            assertTrue(saved.contains("point-block-data"), "migration must persist through the map save path");
            assertTrue(saved.contains(FOOT_DATA));
        }
    }

    @Test
    void migratedDataSurvivesReloadWithoutRemigration() {
        addBed(266, 49, -87, BlockFace.NORTH, FOOT_DATA, HEAD_DATA);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld(anyString())).thenReturn(world);
            new MapSetupService(plugin);
            // The bed is gone from the world now; only the healed file can keep the entry alive.
            blocks.clear();
            MapSetupService reloaded = new MapSetupService(plugin);
            EventMap map = reloaded.find(EventType.BEDWARS, "bedwars").orElseThrow();
            assertEquals(FOOT_DATA, map.pointBlockData().get("bed-1"));
            assertEquals(49, map.points().get("bed-1").getBlockY());
            assertTrue(reloaded.validate(map).isEmpty());
        }
    }

    @Test
    void stripsMarkerWhenNoBedFound() throws IOException {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld(anyString())).thenReturn(world);
            MapSetupService service = new MapSetupService(plugin);
            EventMap map = service.find(EventType.BEDWARS, "bedwars").orElseThrow();
            assertFalse(map.points().containsKey("bed-1"));
            assertFalse(map.pointBlockData().containsKey("bed-1"));
            assertTrue(service.validate(map).contains("BedWars team 1 bed is required"));
            assertFalse(Files.readString(mapsFile()).contains("point-block-data"),
                    "nothing migrated, so the load must not rewrite the file");
        }
    }

    @Test
    void stripsMarkerWhenTwoBedsInRange() {
        addBed(266, 49, -87, BlockFace.NORTH, FOOT_DATA, HEAD_DATA);
        addBed(267, 49, -86, BlockFace.EAST,
                "minecraft:blue_bed[facing=east,occupied=false,part=foot]",
                "minecraft:blue_bed[facing=east,occupied=false,part=head]");
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld(anyString())).thenReturn(world);
            MapSetupService service = new MapSetupService(plugin);
            EventMap map = service.find(EventType.BEDWARS, "bedwars").orElseThrow();
            assertFalse(map.points().containsKey("bed-1"), "ambiguous markers keep the legacy strip behavior");
            assertFalse(map.pointBlockData().containsKey("bed-1"));
        }
    }

    private Path mapsFile() {
        return dataFolder.resolve("maps").resolve("maps.yml");
    }

    private static String key(int x, int y, int z) {
        return x + "," + y + "," + z;
    }

    private void addBed(int footX, int footY, int footZ, BlockFace facing, String footData, String headData) {
        Block foot = mock(Block.class);
        Bed footBed = mock(Bed.class);
        when(footBed.getPart()).thenReturn(Bed.Part.FOOT);
        when(footBed.getFacing()).thenReturn(facing);
        when(footBed.getAsString()).thenReturn(footData);
        stubBlock(foot, footX, footY, footZ, footBed);
        Block head = mock(Block.class);
        Bed headBed = mock(Bed.class);
        when(headBed.getPart()).thenReturn(Bed.Part.HEAD);
        when(headBed.getFacing()).thenReturn(facing);
        when(headBed.getAsString()).thenReturn(headData);
        stubBlock(head, footX + facing.getModX(), footY, footZ + facing.getModZ(), headBed);
        when(head.getRelative(facing.getOppositeFace())).thenReturn(foot);
        blocks.put(key(footX, footY, footZ), foot);
        blocks.put(key(footX + facing.getModX(), footY, footZ + facing.getModZ()), head);
    }

    private void stubBlock(Block block, int x, int y, int z, BlockData data) {
        when(block.getX()).thenReturn(x);
        when(block.getY()).thenReturn(y);
        when(block.getZ()).thenReturn(z);
        when(block.getBlockData()).thenReturn(data);
        when(block.getType()).thenReturn(Material.RED_BED);
        when(block.getLocation()).thenReturn(new Location(world, x, y, z));
    }
}
