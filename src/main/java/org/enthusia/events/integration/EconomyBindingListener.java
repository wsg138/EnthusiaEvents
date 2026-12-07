package org.enthusia.events.integration;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginEnableEvent;
import org.enthusia.events.EnthusiaEventsPlugin;

/**
 * The Vault economy provider is not guaranteed to finish enabling before
 * this plugin does, so the economy binding is refreshed whenever any
 * plugin finishes enabling. Without this, a provider that enables late
 * leaves every charge, refund and reward silently inert for the whole run.
 */
public final class EconomyBindingListener implements Listener {

    private final EnthusiaEventsPlugin plugin;

    public EconomyBindingListener(EnthusiaEventsPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPluginEnable(PluginEnableEvent event) {
        plugin.refreshEconomy();
    }
}
