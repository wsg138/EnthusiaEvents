package org.enthusia.events.util;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.OfflinePlayer;

/**
 * Deposits that cannot silently vanish. The economy provider on the live
 * network does not create an account on deposit, so a payment to a player
 * who has never held a balance fails — and every caller used to discard the
 * response, which meant winners were told they had been paid when nothing
 * had actually moved. Create the account first, then report whether the
 * money really landed so callers can say so honestly.
 */
public final class EconomyDeposits {

    private EconomyDeposits() {
    }

    public static boolean deposit(Economy economy, OfflinePlayer player, double amount) {
        if (economy == null || player == null || amount <= 0.0D) {
            return false;
        }
        if (!economy.hasAccount(player)) {
            economy.createPlayerAccount(player);
        }
        EconomyResponse response = economy.depositPlayer(player, amount);
        return response != null && response.transactionSuccess();
    }
}
