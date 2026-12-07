package org.enthusia.events.command;

import org.bukkit.inventory.ItemStack;
import org.enthusia.events.event.MapCopyService;
import org.enthusia.events.event.MapSetupService;
import org.enthusia.events.kit.EventKitService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tab completion for kit names understands multi-word names: it matches
 * the name typed so far and offers the remainder of the current word.
 */
class AdminCommandTabCompleterKitTest {

    private AdminCommandTabCompleter completer;

    @BeforeEach
    void setUp() {
        EventKitService kitService = mock(EventKitService.class);
        when(kitService.kits()).thenReturn(List.of(
                kit("Classic"), kit("Diamond SMP"), kit("Diamond SMP No Shield"), kit("OP")));
        completer = new AdminCommandTabCompleter(
                mock(MapSetupService.class), mock(MapCopyService.class), kitService);
    }

    private static EventKitService.EventKit kit(String name) {
        return new EventKitService.EventKit(name, new ItemStack[36], new ItemStack[4], null);
    }

    @Test
    void firstWordOffersFullNames() {
        assertEquals(List.of("Diamond SMP", "Diamond SMP No Shield"),
                completer.complete(new String[]{"kit", "select", "Dia"}));
    }

    @Test
    void laterWordsOfferOnlyTheRemainderOfTheCurrentWord() {
        assertEquals(List.of("SMP", "SMP No Shield"),
                completer.complete(new String[]{"kit", "select", "Diamond", "S"}));
        assertEquals(List.of("Shield"),
                completer.complete(new String[]{"kit", "select", "Diamond", "SMP", "No", "S"}));
    }

    @Test
    void overrideCompletesTheKitAfterThePlayerName() {
        assertEquals(List.of("SMP", "SMP No Shield"),
                completer.complete(new String[]{"kit", "override", "Steve", "Diamond", "S"}));
    }

    @Test
    void saveAndListOfferNoCompletions() {
        assertEquals(List.of(), completer.complete(new String[]{"kit", "save", "Brand"}));
        assertEquals(List.of(), completer.complete(new String[]{"kit", "list", "x"}));
    }

    @Test
    void nonMatchingPrefixOffersNothing() {
        assertEquals(List.of(), completer.complete(new String[]{"kit", "select", "Zzz"}));
    }
}
