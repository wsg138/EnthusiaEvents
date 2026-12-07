package org.enthusia.events.util;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.OfflinePlayer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EconomyDepositsTest {

    @Test
    void createsTheAccountBeforeDepositingToAPlayerWhoHasNone() {
        Economy economy = mock(Economy.class);
        OfflinePlayer player = mock(OfflinePlayer.class);
        when(economy.hasAccount(player)).thenReturn(false);
        when(economy.depositPlayer(player, 50.0D))
                .thenReturn(new EconomyResponse(50.0D, 50.0D, EconomyResponse.ResponseType.SUCCESS, ""));

        assertTrue(EconomyDeposits.deposit(economy, player, 50.0D));
        verify(economy).createPlayerAccount(player);
    }

    @Test
    void doesNotRecreateAnExistingAccount() {
        Economy economy = mock(Economy.class);
        OfflinePlayer player = mock(OfflinePlayer.class);
        when(economy.hasAccount(player)).thenReturn(true);
        when(economy.depositPlayer(player, 25.0D))
                .thenReturn(new EconomyResponse(25.0D, 25.0D, EconomyResponse.ResponseType.SUCCESS, ""));

        assertTrue(EconomyDeposits.deposit(economy, player, 25.0D));
        verify(economy, never()).createPlayerAccount(player);
    }

    @Test
    void reportsFailureInsteadOfPretendingTheMoneyMoved() {
        Economy economy = mock(Economy.class);
        OfflinePlayer player = mock(OfflinePlayer.class);
        when(economy.hasAccount(player)).thenReturn(true);
        when(economy.depositPlayer(player, 25.0D))
                .thenReturn(new EconomyResponse(0.0D, 0.0D, EconomyResponse.ResponseType.FAILURE, "no account"));

        assertFalse(EconomyDeposits.deposit(economy, player, 25.0D));
    }

    @Test
    void refusesNonsenseWithoutTouchingTheEconomy() {
        Economy economy = mock(Economy.class);
        OfflinePlayer player = mock(OfflinePlayer.class);

        assertFalse(EconomyDeposits.deposit(null, player, 10.0D));
        assertFalse(EconomyDeposits.deposit(economy, null, 10.0D));
        assertFalse(EconomyDeposits.deposit(economy, player, 0.0D));
        verify(economy, never()).depositPlayer(player, 10.0D);
    }
}
