package org.enthusia.events.kit;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.enthusia.events.EnthusiaEventsPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Kit names must round-trip faithfully: a kit saved as "Diamond SMP" loads
 * as "Diamond SMP" and keeps that name across any later saves, and kit
 * commands address multi-word names as one name.
 */
class EventKitServiceNameTest {

    private static final String DELIVERED_FORMAT = """
            config-version: 1
            kits:
              Classic:
                display-name: Classic
              Diamond SMP:
                display-name: Diamond SMP
              Diamond SMP No Shield:
                display-name: Diamond SMP No Shield
                offhand:
                  ==: org.bukkit.inventory.ItemStack
                  DataVersion: 4903
                  schema_version: 1
                  id: minecraft:air
            """;

    private static final String LEGACY_FORMAT = """
            config-version: 1
            kits:
              diamondsmp:
                display-name: Diamond SMP
              heavy:
                contents: {}
            """;

    @TempDir
    private Path dataFolder;

    private EnthusiaEventsPlugin plugin;
    private Path kitsFile;

    @BeforeEach
    void setUp() {
        plugin = mock(EnthusiaEventsPlugin.class);
        when(plugin.getDataFolder()).thenReturn(dataFolder.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getLogger("EventKitServiceNameTest"));
        kitsFile = dataFolder.resolve("kits").resolve("kits.yml");
    }

    private void writeKitsFile(String contents) throws IOException {
        Files.createDirectories(kitsFile.getParent());
        Files.writeString(kitsFile, contents);
    }

    private static List<String> names(EventKitService service) {
        return service.kits().stream().map(EventKitService.EventKit::name).toList();
    }

    @Test
    void deliveredFormatNamesLoadExactly() throws IOException {
        writeKitsFile(DELIVERED_FORMAT);
        EventKitService service = new EventKitService(plugin);
        assertEquals(List.of("Classic", "Diamond SMP", "Diamond SMP No Shield"), names(service));
        assertTrue(service.kit("diamond smp").isPresent());
        assertTrue(service.kit("Diamond SMP No Shield").isPresent());
    }

    @Test
    void legacyNormalisedKeysHealFromDisplayName() throws IOException {
        writeKitsFile(LEGACY_FORMAT);
        EventKitService service = new EventKitService(plugin);
        // Written by the old save(): section key normalised, real name only
        // in display-name. The name must come back; a section without a
        // display-name keeps its key as its name.
        assertEquals(List.of("Diamond SMP", "heavy"), names(service));
    }

    @Test
    void airOffhandEntryLoadsAsNoOffhand() throws IOException {
        writeKitsFile(DELIVERED_FORMAT);
        EventKitService service = new EventKitService(plugin);
        assertNull(service.kit("Diamond SMP No Shield").orElseThrow().offhand());
    }

    @Test
    void unrelatedSaveKeepsEveryExistingName() throws IOException {
        writeKitsFile(DELIVERED_FORMAT);
        EventKitService service = new EventKitService(plugin);
        assertTrue(service.saveKit(playerWithEmptyOffhand(), "Brand New Kit"));

        EventKitService reloaded = new EventKitService(plugin);
        assertEquals(
                List.of("Brand New Kit", "Classic", "Diamond SMP", "Diamond SMP No Shield"),
                names(reloaded));
        assertNull(reloaded.kit("Brand New Kit").orElseThrow().offhand());
        // The empty offhand is omitted on save, not written back as air.
        assertFalse(Files.readString(kitsFile).contains("minecraft:air"));
    }

    @Test
    void savedMultiWordNameSurvivesFurtherSaves() throws IOException {
        writeKitsFile(DELIVERED_FORMAT);
        EventKitService service = new EventKitService(plugin);
        assertTrue(service.saveKit(playerWithEmptyOffhand(), "My Custom Kit"));
        assertTrue(service.saveKit(playerWithEmptyOffhand(), "Another One"));

        EventKitService reloaded = new EventKitService(plugin);
        assertEquals(
                List.of("Another One", "Classic", "Diamond SMP", "Diamond SMP No Shield", "My Custom Kit"),
                names(reloaded));
    }

    @Test
    void saveKitTrimsAndRejectsUnusableNames() throws IOException {
        writeKitsFile(DELIVERED_FORMAT);
        EventKitService service = new EventKitService(plugin);
        assertTrue(service.saveKit(playerWithEmptyOffhand(), "  Test Kit  "));
        assertEquals("Test Kit", service.kit("test kit").orElseThrow().name());
        assertFalse(service.saveKit(playerWithEmptyOffhand(), "!!!"));
        assertFalse(service.saveKit(playerWithEmptyOffhand(), "   "));
    }

    @Test
    void recordNormalisesAirOffhandToNull() {
        ItemStack air = mock(ItemStack.class);
        when(air.getType()).thenReturn(Material.AIR);
        EventKitService.EventKit kit = new EventKitService.EventKit(
                "X", new ItemStack[36], new ItemStack[4], air);
        assertNull(kit.offhand());
    }

    private Player playerWithEmptyOffhand() {
        Player player = mock(Player.class);
        PlayerInventory inventory = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getStorageContents()).thenReturn(new ItemStack[36]);
        when(inventory.getArmorContents()).thenReturn(new ItemStack[4]);
        ItemStack air = mock(ItemStack.class);
        when(air.getType()).thenReturn(Material.AIR);
        when(air.clone()).thenReturn(air);
        when(inventory.getItemInOffHand()).thenReturn(air);
        return player;
    }
}
