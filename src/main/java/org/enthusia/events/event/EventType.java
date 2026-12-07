package org.enthusia.events.event;

public enum EventType {
    SKYWARS,
    BEDWARS,
    FIGHT_1V1,
    FIGHT_2V2,
    FIGHT_FFA,
    SUMO_1V1,
    SUMO_2V2,
    SUMO_FFA,
    KNOCKBACK_FFA,
    QUAKE,
    ONE_IN_THE_CHAMBER,
    CAPTURE_THE_FLAG,
    CAPTURE_PLAYERS,
    BLOCK_PARTY,
    HOT_POTATO,
    SPLEEF,
    SPLEGG,
    RED_LIGHT_GREEN_LIGHT,
    BOAT_RACE,
    HORSE_RACE,
    ELYTRA_RACE,
    PARKOUR,
    RUNNER,
    SPEEDBUILDERS;

    public static EventType parse(String raw) {
        String normalized = raw == null ? "" : raw.toUpperCase(java.util.Locale.ROOT);
        // No legacy aliases: the one config that carried the "SPLEEG" typo
        // was corrected in the data (audit H3), so a misspelling now fails
        // loudly instead of silently working until someone "fixes" it.
        return EventType.valueOf(normalized);
    }
}
