package org.enthusia.events.command;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.enthusia.events.EnthusiaEventsPlugin;
import org.enthusia.events.kit.EventKitService;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

final class AdminKitCommandHandler {

    private final EnthusiaEventsPlugin plugin;
    private final EventKitService kitService;

    AdminKitCommandHandler(EnthusiaEventsPlugin plugin, EventKitService kitService) {
        this.plugin = plugin;
        this.kitService = kitService;
    }

    boolean handle(CommandSender sender, String[] args) {
        if (args.length < 2) {
            AdminCommandSupport.sendUsage(plugin, sender, "/ee kit <save|list|select|override>", "kits");
            return true;
        }
        return switch (args[1].toLowerCase(Locale.ROOT)) {
            case "save" -> save(sender, args);
            case "list" -> list(sender);
            case "select" -> select(sender, args);
            case "override" -> override(sender, args);
            default -> {
                AdminCommandSupport.sendUsage(plugin, sender, "/ee kit <save|list|select|override>", "kits");
                yield true;
            }
        };
    }

    private boolean save(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "player-only");
            return true;
        }
        if (args.length < 3) {
            AdminCommandSupport.sendUsage(plugin, sender, "/ee kit save <name>", "kits");
            return true;
        }
        String name = kitName(args, 2);
        if (kitService.saveKit(player, name)) {
            plugin.messages().send(sender, "kit-saved", Map.of("kit", name));
        } else {
            plugin.messages().send(sender, "setup-failed", Map.of(
                    "reason", "Kit name needs at least one letter or number."
            ));
        }
        return true;
    }

    private boolean list(CommandSender sender) {
        String kits = kitService.kits().stream()
                .map(EventKitService.EventKit::name)
                .collect(Collectors.joining(", "));
        plugin.messages().send(sender, "kit-list", Map.of("kits", kits.isBlank() ? "none" : kits));
        return true;
    }

    private boolean select(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "player-only");
            return true;
        }
        if (args.length < 3) {
            AdminCommandSupport.sendUsage(plugin, sender, "/ee kit select <name>", "kits");
            return true;
        }
        String name = kitName(args, 2);
        if (kitService.selectKit(player, name)) {
            plugin.messages().send(sender, "kit-selected", Map.of("kit", storedName(name)));
        } else {
            plugin.messages().send(sender, "kit-not-found", Map.of("kit", name));
        }
        return true;
    }

    private boolean override(CommandSender sender, String[] args) {
        if (args.length < 4) {
            AdminCommandSupport.sendUsage(plugin, sender, "/ee kit override <player> <kit>", "kits");
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[2]);
        if (target == null) {
            plugin.messages().send(sender, "event-no-snapshot");
            return true;
        }
        String name = kitName(args, 3);
        if (kitService.selectKit(target, name)) {
            plugin.messages().send(sender, "kit-override", Map.of("player", target.getName(), "kit", storedName(name)));
        } else {
            plugin.messages().send(sender, "kit-not-found", Map.of("kit", name));
        }
        return true;
    }

    /**
     * Kit names may contain spaces ("Diamond SMP"), so a kit command's name
     * is every argument from {@code from} to the end of the line, joined.
     */
    static String kitName(String[] args, int from) {
        return String.join(" ", Arrays.copyOfRange(args, from, args.length)).trim();
    }

    private String storedName(String name) {
        return kitService.kit(name).map(EventKitService.EventKit::name).orElse(name);
    }
}
