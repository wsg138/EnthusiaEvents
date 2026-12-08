package org.enthusia.events.event;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * FIX-9: team-bracket matches (Fight 2v2, Sumo 2v2) spawn each team on
 * its own point. Team maps define one spawn per team (team-1-spawn,
 * team-2-spawn), shared by both members; the old per-player index
 * ((teamIndex * 2) + member offset) put team 1's second member on
 * team 2's point on every standard two-spawn map.
 */
class BracketTeamSpawnIndexTest {

    @Test
    void twoSpawnMapPutsEachTeamOnItsOwnPoint() {
        assertEquals(0, EventManager.bracketTeamSpawnIndex(2, 0));
        assertEquals(1, EventManager.bracketTeamSpawnIndex(2, 1));
    }

    @Test
    void extraTeamsClampToTheLastSpawn() {
        assertEquals(2, EventManager.bracketTeamSpawnIndex(3, 2));
        assertEquals(2, EventManager.bracketTeamSpawnIndex(3, 5));
    }

    @Test
    void singleSpawnMapHostsEveryTeam() {
        assertEquals(0, EventManager.bracketTeamSpawnIndex(1, 0));
        assertEquals(0, EventManager.bracketTeamSpawnIndex(1, 1));
    }

    @Test
    void negativeTeamIndexClampsToTheFirstSpawn() {
        assertEquals(0, EventManager.bracketTeamSpawnIndex(2, -1));
    }
}
