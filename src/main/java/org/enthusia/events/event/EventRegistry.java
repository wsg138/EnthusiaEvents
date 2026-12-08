package org.enthusia.events.event;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.enthusia.events.EnthusiaEventsPlugin;
import org.enthusia.events.config.EventConfigService;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

@SuppressWarnings("PMD.UseConcurrentHashMap")
public final class EventRegistry {

    private final EnthusiaEventsPlugin plugin;
    private final EventConfigService eventConfigService;
    private final Map<EventType, EventDefinition> definitions = new EnumMap<>(EventType.class);

    public EventRegistry(EnthusiaEventsPlugin plugin, EventConfigService eventConfigService) {
        this.plugin = plugin;
        this.eventConfigService = eventConfigService;
        reload();
    }

    public void reload() {
        definitions.clear();
        ConfigurationSection defaults = plugin.getConfig().getConfigurationSection("events.defaults");
        boolean allowTeleport = defaults != null && defaults.getBoolean("allow-teleport", false);
        boolean allowPearl = defaults != null && defaults.getBoolean("allow-ender-pearl", false);
        boolean usesKits = defaults != null && defaults.getBoolean("uses-kits", false);
        for (String raw : plugin.getConfig().getStringList("events.enabled")) {
            EventType type = EventType.parse(raw);
            definitions.put(type, new EventDefinition(
                    type,
                    displayName(type),
                    iconFor(type),
                    descriptionFor(type),
                    allowTeleport,
                    allowPearlFor(type, allowPearl),
                    usesKits
            ));
        }
    }

    private boolean allowPearlFor(EventType type, boolean defaultValue) {
        if (type == EventType.KNOCKBACK_FFA || type == EventType.BEDWARS) {
            return true;
        }
        return defaultValue;
    }

    public List<EventDefinition> all() {
        return definitions.values().stream().filter(d -> d.type() != EventType.SPEEDBUILDERS).toList();
    }

    public List<EventDefinition> randomChoices(int amount) {
        List<EventDefinition> pool = new ArrayList<>(all());
        List<EventDefinition> out = new ArrayList<>();
        while (!pool.isEmpty() && out.size() < amount) {
            out.add(pool.remove(ThreadLocalRandom.current().nextInt(pool.size())));
        }
        return out;
    }

    public EventDefinition definition(EventType type) {
        return definitions.get(type);
    }

    /**
     * Explicit display names: the canonical spellings players know (BedWars,
     * SkyWars) cannot be derived from the enum constants, and auto-derived
     * names misspelled them in every announcement the plugin makes.
     */
    private static final Map<EventType, String> DISPLAY_NAMES = new EnumMap<>(Map.ofEntries(
            Map.entry(EventType.SKYWARS, "SkyWars"),
            Map.entry(EventType.BEDWARS, "BedWars"),
            Map.entry(EventType.FIGHT_1V1, "Fight 1v1"),
            Map.entry(EventType.FIGHT_2V2, "Fight 2v2"),
            Map.entry(EventType.FIGHT_FFA, "Fight FFA"),
            Map.entry(EventType.SUMO_1V1, "Sumo 1v1"),
            Map.entry(EventType.SUMO_2V2, "Sumo 2v2"),
            Map.entry(EventType.SUMO_FFA, "Sumo FFA"),
            Map.entry(EventType.KNOCKBACK_FFA, "Knockback FFA"),
            Map.entry(EventType.QUAKE, "Quake"),
            Map.entry(EventType.ONE_IN_THE_CHAMBER, "One in the Chamber"),
            Map.entry(EventType.CAPTURE_THE_FLAG, "Capture the Flag"),
            Map.entry(EventType.CAPTURE_PLAYERS, "Capture Players"),
            Map.entry(EventType.BLOCK_PARTY, "Block Party"),
            Map.entry(EventType.HOT_POTATO, "Hot Potato"),
            Map.entry(EventType.SPLEEF, "Spleef"),
            Map.entry(EventType.SPLEGG, "Splegg"),
            Map.entry(EventType.RED_LIGHT_GREEN_LIGHT, "Red Light Green Light"),
            Map.entry(EventType.BOAT_RACE, "Boat Race"),
            Map.entry(EventType.HORSE_RACE, "Horse Race"),
            Map.entry(EventType.ELYTRA_RACE, "Elytra Race"),
            Map.entry(EventType.PARKOUR, "Parkour"),
            Map.entry(EventType.RUNNER, "Runner"),
            Map.entry(EventType.SPEEDBUILDERS, "Speedbuilders")
    ));

    /**
     * The canonical display name for a type, whether or not the type is in
     * the enabled list: views that list every type (the browse GUI) must
     * spell Speedbuilders like everything else instead of falling back to
     * the raw enum constant (G-1).
     */
    public String displayNameFor(EventType type) {
        return displayName(type);
    }

    /** The canonical display name, for views that have no registry instance (season views, tools). */
    public static String canonicalDisplayName(EventType type) {
        return displayName(type);
    }

    private static String displayName(EventType type) {
        String explicit = DISPLAY_NAMES.get(type);
        if (explicit != null) {
            return explicit;
        }
        // No derived names: an unregistered type shows its raw constant so
        // the missing entry is obvious instead of silently misspelled.
        return type.name();
    }

    private String descriptionFor(EventType type) {
        return eventConfigService.description(type);
    }

    private Material iconFor(EventType type) {
        return eventConfigService.icon(type);
    }
}
