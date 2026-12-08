package org.enthusia.events.event;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.enthusia.events.EnthusiaEventsPlugin;
import org.enthusia.events.config.EventConfigService;
import org.enthusia.events.config.Messages;
import org.enthusia.events.kit.EventKitService;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Test-only inspection of legacy private state; do not widen the production API for fixtures.
@SuppressWarnings("PMD.AvoidAccessibilityAlteration")
class PaidStartRefundTest {

    private static final double COST = 150.0D;

    private record Fixture(EventManager manager, Economy economy, Messages messages,
                           OfflinePlayer offlineStarter, Player onlineStarter) {
    }

    private Fixture fixture(EventPhase phase, boolean refundEnabled) {
        EnthusiaEventsPlugin plugin = mock(EnthusiaEventsPlugin.class);
        YamlConfiguration config = new YamlConfiguration();
        config.set("economy.manual-start-cost", COST);
        config.set("economy.random-start-cost", 750.0D);
        config.set("economy.insufficient-player-refund", refundEnabled);
        when(plugin.getConfig()).thenReturn(config);
        Messages messages = mock(Messages.class);
        when(plugin.messages()).thenReturn(messages);
        Economy economy = mock(Economy.class);
        when(economy.hasAccount(any(OfflinePlayer.class))).thenReturn(true);
        when(economy.depositPlayer(any(OfflinePlayer.class), anyDouble()))
                .thenReturn(new net.milkbowl.vault.economy.EconomyResponse(
                        COST, COST, net.milkbowl.vault.economy.EconomyResponse.ResponseType.SUCCESS, ""));
        when(plugin.getLogger()).thenReturn(java.util.logging.Logger.getLogger("PaidStartRefundTest"));
        EventConfigService eventConfigService = mock(EventConfigService.class);
        when(eventConfigService.minPlayers(any(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(2);
        EventManager manager = new EventManager(plugin, null, mock(PlayerSnapshotService.class), null,
                economy, null, eventConfigService, mock(EventKitService.class), null);
        UUID starterId = UUID.randomUUID();
        EventSession session = new EventSession(
                new EventDefinition(EventType.SKYWARS, "SkyWars", Material.STICK, "", false, false, false), phase);
        session.recordPaidStart(starterId, COST);
        setSession(manager, session);
        OfflinePlayer offlineStarter = mock(OfflinePlayer.class);
        Player onlineStarter = mock(Player.class);
        when(offlineStarter.getPlayer()).thenReturn(onlineStarter);
        return new Fixture(manager, economy, messages, offlineStarter, onlineStarter);
    }

    private void stubBukkit(MockedStatic<Bukkit> bukkit, Fixture fixture, UUID starterId) {
        bukkit.when(() -> Bukkit.getOfflinePlayer(starterId)).thenReturn(fixture.offlineStarter());
    }

    private UUID starterIdOf(EventManager manager) throws Exception {
        var field = EventManager.class.getDeclaredField("session");
        field.setAccessible(true);
        EventSession session = (EventSession) field.get(manager);
        return session.paidStarterId();
    }

    private void setSession(EventManager manager, EventSession session) {
        try {
            var field = EventManager.class.getDeclaredField("session");
            field.setAccessible(true);
            field.set(manager, session);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Test
    void forceStopBeforeActiveRefundsTheStarter() throws Exception {
        Fixture fixture = fixture(EventPhase.JOIN, true);
        UUID starterId = starterIdOf(fixture.manager());
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            stubBukkit(bukkit, fixture, starterId);
            fixture.manager().stop("admin-force");
        }
        verify(fixture.economy()).depositPlayer(fixture.offlineStarter(), COST);
        verify(fixture.messages()).send(fixture.onlineStarter(), "event-start-refunded", Map.of("amount", "150"));
    }

    @Test
    void forceStopDuringActiveKeepsTheFee() throws Exception {
        Fixture fixture = fixture(EventPhase.ACTIVE, true);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            fixture.manager().stop("admin-force");
        }
        verify(fixture.economy(), never()).depositPlayer(any(OfflinePlayer.class), anyDouble());
    }

    @Test
    void notEnoughPlayersRefundsWhenTheConfigKeyIsOn() throws Exception {
        Fixture fixture = fixture(EventPhase.JOIN, true);
        UUID starterId = starterIdOf(fixture.manager());
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            stubBukkit(bukkit, fixture, starterId);
            invokeCancelForNotEnoughPlayers(fixture.manager());
        }
        verify(fixture.economy()).depositPlayer(fixture.offlineStarter(), COST);
    }

    @Test
    void notEnoughPlayersKeepsTheFeeWhenTheConfigKeyIsOff() throws Exception {
        Fixture fixture = fixture(EventPhase.JOIN, false);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            invokeCancelForNotEnoughPlayers(fixture.manager());
        }
        verify(fixture.economy(), never()).depositPlayer(any(OfflinePlayer.class), anyDouble());
    }

    @Test
    void manualStartCostHonoursFreePermissionAndConfig() {
        EnthusiaEventsPlugin plugin = mock(EnthusiaEventsPlugin.class);
        YamlConfiguration config = new YamlConfiguration();
        config.set("economy.manual-start-cost", COST);
        config.set("economy.random-start-cost", 750.0D);
        when(plugin.getConfig()).thenReturn(config);
        Economy economy = mock(Economy.class);
        EventManager manager = new EventManager(plugin, null, mock(PlayerSnapshotService.class), null,
                economy, null, null, mock(EventKitService.class), null);
        Player freePlayer = mock(Player.class);
        when(freePlayer.hasPermission("enthusia.events.start.free")).thenReturn(true);
        Player payingPlayer = mock(Player.class);
        when(payingPlayer.hasPermission("enthusia.events.start.free")).thenReturn(false);
        assertEquals(0.0D, manager.manualStartCost(freePlayer, false));
        assertEquals(COST, manager.manualStartCost(payingPlayer, false));
        assertEquals(750.0D, manager.manualStartCost(payingPlayer, true));
        assertEquals(0.0D, manager.manualStartCost(null, false));
    }

    private void invokeCancelForNotEnoughPlayers(EventManager manager) throws Exception {
        Method method = EventManager.class.getDeclaredMethod("cancelForNotEnoughPlayers");
        method.setAccessible(true);
        method.invoke(manager);
    }
}
