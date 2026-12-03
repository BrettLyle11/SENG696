package diplomacy.gamemaster;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import diplomacy.model.GameConfig;
import diplomacy.model.MapSnapshot;
import diplomacy.model.PersonalityAssignment;
import diplomacy.model.Power;
import diplomacy.model.Powers;
import diplomacy.model.Territory;
import diplomacy.model.Unit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Configuration checks and the generated board (UC 01 steps 2 and 3). */
class GameSetupTest {

    static GameConfig config(String human, int turnLimit) {
        List<PersonalityAssignment> personalities = new ArrayList<>();
        for (String name : Powers.names()) {
            if (!name.equals(human)) {
                personalities.add(new PersonalityAssignment(name, "Diplomat"));
            }
        }
        return new GameConfig(Powers.COUNT, human, personalities, turnLimit);
    }

    @Test
    void acceptsFiveAiPowersAndOneHuman() {
        GameSetup setup = new GameSetup();
        assertTrue(setup.validate(config("Avaria", 20)), setup.getError());
    }

    @Test
    void rejectsBadConfigurationsWithAReason() {
        GameSetup setup = new GameSetup();

        GameConfig wrongCount = config("Avaria", 20);
        wrongCount.setNumPowers(5);
        assertFalse(setup.validate(wrongCount));
        assertNotNull(setup.getError());

        assertFalse(setup.validate(config("Atlantis", 20)), "the human power must be one of the six");
        assertFalse(setup.validate(config("Avaria", 0)), "the turn limit must be at least 1");

        GameConfig missing = config("Avaria", 20);
        missing.getPersonalities().remove(0);
        assertFalse(setup.validate(missing), "every AI power needs a personality");
        assertTrue(setup.getError().contains("Brennmark"), setup.getError());

        GameConfig humanHasOne = config("Avaria", 20);
        humanHasOne.getPersonalities().add(new PersonalityAssignment("Avaria", "Diplomat"));
        assertFalse(setup.validate(humanHasOne), "the human power takes no AI personality");

        assertFalse(setup.validate(null));
    }

    @Test
    void assignsAPersonalityToEachAiPowerOnly() {
        Map<Power, String> assignment = new GameSetup().assignPowers(config("Castellane", 20));
        assertEquals(5, assignment.size());
        for (Map.Entry<Power, String> entry : assignment.entrySet()) {
            assertFalse(entry.getKey().getIsHuman());
            assertEquals("Diplomat", entry.getValue());
        }
    }

    @Test
    void everyGeneratedBoardIsAFairStart() {
        for (long seed = 0; seed < 300; seed++) {
            MapModel board = new GameSetup(new Random(seed)).createBoard(config("Avaria", 20));
            MapSnapshot map = board.snapshot();
            String label = "seed " + seed;

            assertEquals(45, map.getTerritories().size(), label);
            assertEquals(21, map.supplyCentreTotal(), label);
            assertEquals(0, map.getTurn(), label);

            Set<String> ids = new HashSet<>();
            Set<String> names = new HashSet<>();
            for (Territory t : map.getTerritories()) {
                assertTrue(ids.add(t.getId()), label + ": duplicate id " + t.getId());
                assertTrue(names.add(t.getName()), label + ": duplicate name " + t.getName());
                assertTrue(t.getNeighbours().size() >= 2, label + ": " + t + " is nearly cut off");
                for (String neighbour : t.getNeighbours()) {
                    assertTrue(map.adjacent(neighbour, t.getId()), label + ": border " + t.getId() + "-" + neighbour
                        + " is one-way");
                }
            }
            assertEquals(45, reachableFrom(map, map.getTerritories().get(0).getId()).size(), label + ": map is split");

            assertEquals(6, board.powers().size(), label);
            for (Power power : board.powers()) {
                List<Unit> units = map.unitsOf(power);
                assertEquals(2, units.size(), label + ": " + power);
                assertEquals(3, map.territoriesOf(power).size(), label + ": " + power);
                assertEquals(2, map.supplyCount(power), label + ": " + power);
                Set<String> neutralInReach = new HashSet<>();
                for (Unit unit : units) {
                    assertTrue(map.territory(unit.getTerritoryId()).getIsSupplyCentre(), label);
                    for (String next : map.neighbours(unit.getTerritoryId())) {
                        if (map.territory(next).getIsSupplyCentre() && map.ownerOf(next) == null) {
                            neutralInReach.add(next);
                        }
                    }
                }
                // Its own neutral supply centre, and the one it contests with the power facing it.
                assertTrue(neutralInReach.size() >= 2, label + ": " + power + " reaches only " + neutralInReach);
            }
            assertEquals(1, humans(board), label);
        }
    }

    @Test
    void boardsDifferFromGameToGame() {
        Set<String> layouts = new HashSet<>();
        for (long seed = 0; seed < 20; seed++) {
            MapSnapshot map = new GameSetup(new Random(seed)).createBoard(config("Avaria", 20)).snapshot();
            StringBuilder layout = new StringBuilder();
            for (Territory t : map.getTerritories()) {
                List<String> neighbours = new ArrayList<>(t.getNeighbours());
                Collections.sort(neighbours);
                layout.append(t.getId()).append(neighbours).append(t.getIsSupplyCentre());
            }
            layouts.add(layout.toString());
        }
        assertEquals(20, layouts.size());
    }

    private static int humans(MapModel board) {
        int humans = 0;
        for (Power power : board.powers()) {
            if (power.getIsHuman()) {
                humans++;
            }
        }
        return humans;
    }

    private static Set<String> reachableFrom(MapSnapshot map, String start) {
        Set<String> seen = new HashSet<>();
        List<String> frontier = new ArrayList<>();
        frontier.add(start);
        seen.add(start);
        while (!frontier.isEmpty()) {
            String current = frontier.remove(frontier.size() - 1);
            for (String next : map.neighbours(current)) {
                if (seen.add(next)) {
                    frontier.add(next);
                }
            }
        }
        return seen;
    }
}
