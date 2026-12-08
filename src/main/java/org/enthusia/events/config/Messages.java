package org.enthusia.events.config;

import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

public final class Messages {

    private final Plugin plugin;
    private File file;
    private FileConfiguration config;

    public Messages(Plugin plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        if (file == null) {
            file = new File(plugin.getDataFolder(), "messages.yml");
        }
        if (!file.exists()) {
            plugin.saveResource("messages.yml", false);
        }
        config = YamlConfiguration.loadConfiguration(file);
        InputStream stream = plugin.getResource("messages.yml");
        if (stream != null) {
            YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(stream, StandardCharsets.UTF_8)
            );
            config.setDefaults(defaults);
            config.options().copyDefaults(true);
            upgradeManagedMessages(defaults);
            try {
                config.save(file);
            } catch (IOException e) {
                plugin.getLogger().warning("Failed to save messages.yml defaults: " + e.getMessage());
            }
        }
    }

    public String get(String key) {
        String raw = config.getString(key, "");
        return ChatColor.translateAlternateColorCodes('&', raw.replace("{prefix}", config.getString("prefix", "")));
    }

    /**
     * The one configured chat prefix, colour-translated. Every broadcast in
     * the plugin uses this (or a message key containing {prefix}); no code
     * may hardcode its own "[Events]" variant.
     */
    public String prefix() {
        return ChatColor.translateAlternateColorCodes('&', config.getString("prefix", ""));
    }

    public void send(CommandSender sender, String key) {
        sender.sendMessage(get(key));
    }

    public String format(String key, Map<String, String> placeholders) {
        String value = get(key);
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            value = value.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        return value;
    }

    public void send(CommandSender sender, String key, Map<String, String> placeholders) {
        sender.sendMessage(format(key, placeholders));
    }

    public java.util.List<String> getList(String key) {
        return formatList(key, Map.of());
    }

    public java.util.List<String> formatList(String key, Map<String, String> placeholders) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        for (String raw : config.getStringList(key)) {
            String value = ChatColor.translateAlternateColorCodes('&',
                    raw.replace("{prefix}", config.getString("prefix", "")));
            for (Map.Entry<String, String> entry : placeholders.entrySet()) {
                value = value.replace("{" + entry.getKey() + "}", entry.getValue());
            }
            lines.add(value);
        }
        return lines;
    }

    public void sendList(CommandSender sender, String key) {
        for (String line : getList(key)) {
            sender.sendMessage(line);
        }
    }

    private void upgradeManagedMessages(YamlConfiguration defaults) {
        // Dead keys removed from the defaults (audit C5): they had no send
        // sites, so staff editing them changed nothing. Drop them from
        // existing files too so the file stops lying. event-admin-status
        // and private-event-invite joined the list in polish batch 3: the
        // status output is a multi-line block now (G4) and private invites
        // are sent as a clickable component built from other keys (F9).
        for (String deadKey : List.of("vote-started", "vote-starting-soon",
                "join-countdown-started", "countdown-started", "manual-started",
                "event-admin-status", "private-event-invite")) {
            if (config.contains(deadKey)) {
                config.set(deadKey, null);
            }
        }
        replaceIfOld(defaults, "manual-event-started-by",
                "{prefix}&e{event} has been started by &f{player}&e. Run &f/event join&e.");
        replaceIfOld(defaults, "manual-event-started-by",
                "{prefix}&6{event}&7 was started by &f{player}&7.");
        replaceIfOld(defaults, "countdown-tick",
                "{prefix}&e{event} starting in &f{seconds}&e seconds. Players: &f{players}/{min}&e.");
        replaceIfOld(defaults, "countdown-tick",
                "{prefix}&6{event}&7 starts in &f{seconds}s&8 | &7Players: &f{players}/{min}");
        replaceIfOld(defaults, "force-started",
                "{prefix}&aStarted &f{event}&a. Players can now run &f/event join&a.");
        replaceIfOld(defaults, "event-active-started",
                "{prefix}&a{event} has started.");
        replaceIfOld(defaults, "event-ended",
                "{prefix}&e{event} ended. Winner(s): &f{winners}&e.");
        replaceIfOld(defaults, "event-ended-no-winner",
                "{prefix}&e{event} ended with no winner.");
        replaceIfOld(defaults, "event-winner-paid",
                "{prefix}&aYou won &f${amount}&a from the event.");
        replaceIfOld(defaults, "config-reset-done",
                "{prefix}&aReset config.yml and messages.yml defaults. Map setup data was kept.");
        replaceIfOld(defaults, "event-eliminated",
                "{prefix}&cYou were eliminated: &f{reason}&c.");
        replaceIfOld(defaults, "setup-wizard-opened",
                "{prefix}&aOpened setup wizard for &f{event}&a map &f{map}&a. Face the direction players should face, then click blocks.");
        // Polish batch 3 (MINOR tier): defaults whose wording changed.
        replaceIfOld(defaults, "event-join-blocked-unrestored",
                "{prefix}&cYou have an unrestored event snapshot. Ask staff to run &f/ee emergencyrestore <player>&c before joining another event.");
        replaceIfOld(defaults, "vote-winner",
                "{prefix}&6{event}&7 won the vote.");
        replaceIfOld(defaults, "countdown-tick",
                "{prefix}&6{event}&7 starts in &f{time}&8 | &7Players joined: &f{players}");
        replaceIfOld(defaults, "event-ended",
                "{prefix}&6{event}&7 ended. Winner: &f{winners}&7.");
        replaceIfOld(defaults, "event-advanced",
                "{prefix}&7The event has been advanced by an admin.");
        // Batch 3's first wording read "Click to join to join this private
        // event." - migrate anyone who picked it up during the batch.
        replaceIfOld(defaults, "private-invite-tail",
                "&7 to join this private event.");
        // Fix batch (Dec 2026): start-failure reasons are full sentences
        // that end with their own period, so the templates no longer add
        // a second one ("...already running..").
        replaceIfOld(defaults, "event-start-failed",
                "{prefix}&cCould not start event: &f{reason}&c.");
        replaceIfOld(defaults, "force-start-failed",
                "{prefix}&cCould not start that event: &f{reason}&c.");
        // Fix batch (Dec 2026): recovery isolation does not clear on its
        // own; only a staff member can release the player (FIX-5).
        replaceIfOld(defaults, "recovery-isolation-blocked",
                "{prefix}&cYour inventory is being checked by staff after an event restore problem. Hang tight - this clears on its own, or ask a staff member for help.");
    }

    private void replaceIfOld(YamlConfiguration defaults, String key, String oldValue) {
        String current = config.getString(key, "");
        String updated = defaults.getString(key, current);
        if (current.equals(oldValue)) {
            config.set(key, updated);
        }
    }
}
