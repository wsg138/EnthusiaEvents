package org.enthusia.events.command;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.enthusia.events.EnthusiaEventsPlugin;
import org.enthusia.events.event.EventManager;
import org.enthusia.events.event.MapCopyService;
import org.enthusia.events.event.MapSetupService;
import org.enthusia.events.gui.RestoreConfirmGui;
import org.enthusia.events.kit.EventKitService;
import org.enthusia.events.setup.SetupWizard;

import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class AdminCommand implements CommandExecutor, TabCompleter {

    private static final Map<String, String> HELP_TOPICS = Map.of(
            "core", "help-admin-core",
            "session", "help-admin-session",
            "recovery", "help-admin-recovery",
            "maps", "help-admin-maps",
            "setup", "help-admin-setup",
            "kits", "help-admin-kits",
            "loot", "help-admin-kits"
    );

    private final EnthusiaEventsPlugin plugin;
    private final AdminCoreCommandHandler coreHandler;
    private final AdminMapCommandHandler mapHandler;
    private final AdminSetupCommandHandler setupHandler;
    private final AdminKitCommandHandler kitHandler;
    private final AdminCommandTabCompleter tabCompleter;

    public AdminCommand(EnthusiaEventsPlugin plugin, EventManager eventManager, MapSetupService mapSetupService,
                        SetupWizard setupWizard, MapCopyService mapCopyService, RestoreConfirmGui restoreConfirmGui,
                        EventKitService kitService) {
        this.plugin = plugin;
        this.coreHandler = new AdminCoreCommandHandler(plugin, eventManager, mapSetupService, restoreConfirmGui);
        this.mapHandler = new AdminMapCommandHandler(plugin, eventManager, mapSetupService, mapCopyService);
        this.setupHandler = new AdminSetupCommandHandler(plugin, mapSetupService, setupWizard);
        this.kitHandler = new AdminKitCommandHandler(plugin, kitService);
        this.tabCompleter = new AdminCommandTabCompleter(mapSetupService, mapCopyService, kitService);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("enthusia.events.admin")) {
            plugin.messages().send(sender, "no-permission");
            return true;
        }
        if (args.length == 0) {
            sendHelp(sender, null);
            return true;
        }
        if (args[0].equalsIgnoreCase("help")) {
            sendHelp(sender, args.length >= 2 ? args[1] : null);
            return true;
        }
        if (plugin.toolsCommands().handle(sender, args)) return true;
        boolean handled = switch (args[0].toLowerCase(Locale.ROOT)) {
            case "map" -> mapHandler.handle(sender, args);
            case "setup" -> setupHandler.handle(sender, args);
            case "kit" -> kitHandler.handle(sender, args);
            default -> coreHandler.handle(sender, args);
        };
        if (!handled) {
            sendFallback(sender, args);
        }
        return true;
    }

    private void sendHelp(CommandSender sender, String topic) {
        String key = topic == null ? null : HELP_TOPICS.get(topic.toLowerCase(Locale.ROOT));
        if (key == null) {
            plugin.messages().sendList(sender, "help-admin");
            if (topic != null) {
                plugin.messages().sendList(sender, "help-admin-core");
            }
            return;
        }
        plugin.messages().sendList(sender, key);
    }

    private void sendFallback(CommandSender sender, String[] args) {
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "map" -> plugin.messages().send(sender, "tools-usage",
                    Map.of("usage", "/ee map <create|list|status|clear|export|teleport> ... - see /ee help maps"));
            case "kit" -> plugin.messages().send(sender, "tools-usage",
                    Map.of("usage", "/ee kit <save|list|select|override> - see /ee help kits"));
            case "restore" -> plugin.messages().send(sender, "tools-usage",
                    Map.of("usage", "/ee restore <player>"));
            case "remove" -> plugin.messages().send(sender, "tools-usage",
                    Map.of("usage", "/ee remove <player>"));
            default -> plugin.messages().send(sender, "admin-unknown-command",
                    Map.of("command", args[0]));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return tabCompleter.complete(args);
    }
}
