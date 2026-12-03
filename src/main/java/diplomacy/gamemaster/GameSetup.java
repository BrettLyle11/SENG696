package diplomacy.gamemaster;

import diplomacy.model.GameConfig;
import diplomacy.model.PersonalityAssignment;
import diplomacy.model.Power;
import diplomacy.model.Powers;
import diplomacy.model.Territory;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

/**
 * Validates a game configuration, generates the 45-territory map with its supply centres and
 * starting units, and pairs each AI power with its personality (Class 05; UC 01 steps 2 to 4).
 *
 * <p>The map is generated afresh for every game. Its territories are the cells of a 9 by 5
 * honeycomb. Some borders are closed at random, six home regions are placed around the edge,
 * and neutral supply centres are placed so that every power has one within reach and shares
 * one with the power facing it. Each power starts with three territories, two of them supply
 * centres, and a unit on each supply centre.
 */
public class GameSetup {
    static final int COLUMNS = 9;
    static final int ROWS = 5;
    /** 45 territories. */
    static final int CELLS = COLUMNS * ROWS;
    /** How many of the honeycomb's borders are closed, to make each map different. */
    static final int CLOSED_BORDERS = 14;
    static final int MIN_TURN_LIMIT = 1;
    static final int MAX_TURN_LIMIT = 200;
    private static final int ATTEMPTS = 60;

    /** The six home regions as {column, row} cells. The first two cells of each are supply centres. */
    private static final int[][][] HOMES = {
        {{1, 0}, {0, 1}, {0, 0}},
        {{3, 1}, {4, 1}, {4, 0}},
        {{7, 0}, {7, 1}, {8, 0}},
        {{1, 4}, {0, 3}, {0, 4}},
        {{3, 3}, {4, 3}, {4, 4}},
        {{7, 4}, {7, 3}, {8, 4}},
    };
    /** Home regions that face each other across the middle row and share a contested supply centre. */
    private static final int[][] FACING = {{0, 3}, {1, 4}, {2, 5}};

    /** Territory names with their three-letter ids. 45 of them are drawn for each map. */
    private static final String[][] NAMES = {
        {"ald", "Aldmere"}, {"amb", "Amberly"}, {"ash", "Ashenford"}, {"bla", "Blackmere"}, {"bra", "Brannoch"},
        {"bri", "Briarwood"}, {"cae", "Caerwyn"}, {"cin", "Cinderpeak"}, {"col", "Coldharbor"}, {"daw", "Dawnmere"},
        {"dee", "Deepwell"}, {"dun", "Dunmarrow"}, {"elm", "Elmstead"}, {"emb", "Emberfall"}, {"esk", "Eskeld"},
        {"far", "Farrowmoor"}, {"fer", "Fernhollow"}, {"fox", "Foxglen"}, {"fro", "Frostgate"}, {"gle", "Glenhaven"},
        {"gol", "Goldmead"}, {"gre", "Greywater"}, {"har", "Harrowick"}, {"hig", "Highmoor"}, {"hol", "Hollowmere"},
        {"iro", "Ironvale"}, {"ist", "Istmark"}, {"jad", "Jadecliff"}, {"jor", "Jorvale"}, {"kel", "Kelspire"},
        {"kin", "Kingsbarrow"}, {"lak", "Lakemont"}, {"lon", "Longstrand"}, {"lor", "Lorwyn"}, {"mar", "Marrowdeep"},
        {"mis", "Mistwood"}, {"mos", "Mossgrave"}, {"net", "Nethermoor"}, {"nor", "Northolt"}, {"oak", "Oakhollow"},
        {"old", "Oldbridge"}, {"pal", "Palewater"}, {"pin", "Pinecrest"}, {"qui", "Quillon"}, {"rav", "Ravensreach"},
        {"red", "Redcairn"}, {"riv", "Riverbend"}, {"sal", "Saltmarsh"}, {"sil", "Silverrun"}, {"sta", "Starfall"},
        {"sto", "Stonewatch"}, {"sun", "Sunreach"}, {"tho", "Thornwick"}, {"tid", "Tidewatch"}, {"umb", "Umbervale"},
        {"upl", "Upland"}, {"val", "Valewind"}, {"vin", "Vintmoor"}, {"wes", "Westmarch"}, {"whi", "Whitecliff"},
        {"wol", "Wolfden"}, {"yar", "Yarrowfen"}, {"zep", "Zephyrholm"},
    };

    private final Random random;
    private String error;

    public GameSetup() {
        this(new Random());
    }

    /** A setup with a fixed source of randomness, so tests can reproduce a map. */
    public GameSetup(Random random) {
        this.random = random;
    }

    /**
     * Checks a configuration: exactly six powers, of which one is the human and five are AI
     * Players that each have a personality, and a turn limit in range. If it returns false,
     * getError() says why.
     */
    public boolean validate(GameConfig cfg) {
        error = check(cfg);
        return error == null;
    }

    /** Why the last validate() failed, or null if it passed. */
    public String getError() {
        return error;
    }

    private String check(GameConfig cfg) {
        if (cfg == null) {
            return "there is no game configuration";
        }
        if (cfg.getNumPowers() != Powers.COUNT) {
            return "a game needs exactly " + Powers.COUNT + " powers (5 AI powers and 1 human), not "
                + cfg.getNumPowers();
        }
        if (!Powers.isPower(cfg.getHumanPower())) {
            return "'" + cfg.getHumanPower() + "' is not a power; choose one of " + Powers.names();
        }
        if (cfg.getTurnLimit() < MIN_TURN_LIMIT || cfg.getTurnLimit() > MAX_TURN_LIMIT) {
            return "the turn limit must be between " + MIN_TURN_LIMIT + " and " + MAX_TURN_LIMIT;
        }
        Set<String> assigned = new HashSet<>();
        for (PersonalityAssignment a : cfg.getPersonalities()) {
            if (!Powers.isPower(a.getPowerName())) {
                return "a personality is assigned to '" + a.getPowerName() + "', which is not a power";
            }
            if (a.getPowerName().equals(cfg.getHumanPower())) {
                return "the human power " + cfg.getHumanPower() + " cannot be given an AI personality";
            }
            if (a.getPersonalityName() == null || a.getPersonalityName().trim().isEmpty()) {
                return a.getPowerName() + " has no personality";
            }
            if (!assigned.add(a.getPowerName())) {
                return a.getPowerName() + " is given more than one personality";
            }
        }
        for (String name : Powers.names()) {
            if (!name.equals(cfg.getHumanPower()) && !assigned.contains(name)) {
                return "the AI power " + name + " has no personality";
            }
        }
        return null;
    }

    /** The personality each AI power is to play with, in roster order. The human power is not in it. */
    public Map<Power, String> assignPowers(GameConfig cfg) {
        Map<Power, String> assignment = new LinkedHashMap<>();
        for (Power power : Powers.forGame(cfg.getHumanPower())) {
            if (!power.getIsHuman()) {
                assignment.put(power, cfg.personalityOf(power.getName()));
            }
        }
        return assignment;
    }

    /** Generates the board for a game: 45 territories, the supply centres and the starting units. */
    public MapModel createBoard(GameConfig cfg) {
        List<Power> powers = Powers.forGame(cfg.getHumanPower());
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            MapModel board = build(powers, CLOSED_BORDERS);
            if (board != null) {
                return board;
            }
        }
        // The open honeycomb always has room for every supply centre.
        return build(powers, 0);
    }

    private MapModel build(List<Power> powers, int bordersToClose) {
        List<Set<Integer>> borders = honeycomb();
        int[] homeOf = new int[CELLS];
        Arrays.fill(homeOf, -1);
        for (int slot = 0; slot < HOMES.length; slot++) {
            for (int[] cell : HOMES[slot]) {
                homeOf[index(cell)] = slot;
            }
        }
        closeBorders(borders, homeOf, bordersToClose);

        // How far every cell is from each power's two starting units.
        int[][] distance = new int[HOMES.length][];
        for (int slot = 0; slot < HOMES.length; slot++) {
            distance[slot] = distances(borders, Arrays.asList(index(HOMES[slot][0]), index(HOMES[slot][1])));
        }

        Set<Integer> centres = new TreeSet<>();
        for (int[][] home : HOMES) {
            centres.add(index(home[0]));
            centres.add(index(home[1]));
        }
        // One neutral supply centre next to each power's units and out of every other power's reach.
        for (int slot = 0; slot < HOMES.length; slot++) {
            List<Integer> candidates = new ArrayList<>();
            for (int cell = 0; cell < CELLS; cell++) {
                if (homeOf[cell] < 0 && !centres.contains(cell) && distance[slot][cell] == 1
                        && nearestOther(distance, cell, slot, -1) >= 2) {
                    candidates.add(cell);
                }
            }
            if (candidates.isEmpty()) {
                return null;
            }
            centres.add(candidates.get(random.nextInt(candidates.size())));
        }
        // One contested supply centre between each pair of facing homes, equally close to both.
        for (int[] pair : FACING) {
            List<Integer> candidates = new ArrayList<>();
            for (int cell = 0; cell < CELLS; cell++) {
                if (homeOf[cell] < 0 && !centres.contains(cell) && distance[pair[0]][cell] == 1
                        && distance[pair[1]][cell] == 1 && nearestOther(distance, cell, pair[0], pair[1]) >= 2) {
                    candidates.add(cell);
                }
            }
            if (candidates.isEmpty()) {
                return null;
            }
            centres.add(candidates.get(random.nextInt(candidates.size())));
        }

        List<String[]> names = new ArrayList<>(Arrays.asList(NAMES));
        Collections.shuffle(names, random);
        List<Power> seating = new ArrayList<>(powers);
        Collections.shuffle(seating, random);

        MapModel board = new MapModel();
        for (Power power : powers) {
            board.addPower(power);
        }
        for (int cell = 0; cell < CELLS; cell++) {
            List<String> neighbours = new ArrayList<>();
            for (int other : borders.get(cell)) {
                neighbours.add(names.get(other)[0]);
            }
            Collections.sort(neighbours);
            board.addTerritory(new Territory(names.get(cell)[0], names.get(cell)[1], centres.contains(cell), neighbours));
        }
        for (int slot = 0; slot < HOMES.length; slot++) {
            Power power = seating.get(slot);
            for (int[] cell : HOMES[slot]) {
                board.setOwner(names.get(index(cell))[0], power);
            }
            board.placeUnit(power, names.get(index(HOMES[slot][0]))[0]);
            board.placeUnit(power, names.get(index(HOMES[slot][1]))[0]);
        }
        return board;
    }

    private static int index(int[] cell) {
        return cell[1] * COLUMNS + cell[0];
    }

    /** The borders of a honeycomb in which every odd row is shifted half a cell to the right. */
    private static List<Set<Integer>> honeycomb() {
        List<Set<Integer>> borders = new ArrayList<>();
        for (int i = 0; i < CELLS; i++) {
            borders.add(new TreeSet<>());
        }
        for (int row = 0; row < ROWS; row++) {
            for (int column = 0; column < COLUMNS; column++) {
                int cell = row * COLUMNS + column;
                if (column + 1 < COLUMNS) {
                    join(borders, cell, cell + 1);
                }
                if (row + 1 < ROWS) {
                    int left = row % 2 == 0 ? column - 1 : column;
                    for (int below = left; below <= left + 1; below++) {
                        if (below >= 0 && below < COLUMNS) {
                            join(borders, cell, (row + 1) * COLUMNS + below);
                        }
                    }
                }
            }
        }
        return borders;
    }

    private static void join(List<Set<Integer>> borders, int a, int b) {
        borders.get(a).add(b);
        borders.get(b).add(a);
    }

    /**
     * Closes borders at random. A home region keeps its internal borders, no territory is left
     * with fewer than three neighbours, and the map stays in one piece.
     */
    private void closeBorders(List<Set<Integer>> borders, int[] homeOf, int count) {
        List<int[]> open = new ArrayList<>();
        for (int a = 0; a < CELLS; a++) {
            for (int b : borders.get(a)) {
                if (a < b && !(homeOf[a] >= 0 && homeOf[a] == homeOf[b])) {
                    open.add(new int[] {a, b});
                }
            }
        }
        Collections.shuffle(open, random);
        int closed = 0;
        for (int[] border : open) {
            if (closed == count) {
                break;
            }
            int a = border[0];
            int b = border[1];
            if (borders.get(a).size() <= 3 || borders.get(b).size() <= 3) {
                continue;
            }
            borders.get(a).remove(b);
            borders.get(b).remove(a);
            if (reaches(distances(borders, Collections.singletonList(a)), b)) {
                closed++;
            } else {
                join(borders, a, b);
            }
        }
    }

    private static boolean reaches(int[] distance, int cell) {
        return distance[cell] != Integer.MAX_VALUE;
    }

    /** The number of borders crossed from the nearest source to every cell. */
    private static int[] distances(List<Set<Integer>> borders, List<Integer> sources) {
        int[] distance = new int[CELLS];
        Arrays.fill(distance, Integer.MAX_VALUE);
        Deque<Integer> queue = new ArrayDeque<>();
        for (int source : sources) {
            distance[source] = 0;
            queue.add(source);
        }
        while (!queue.isEmpty()) {
            int cell = queue.poll();
            for (int next : borders.get(cell)) {
                if (distance[next] == Integer.MAX_VALUE) {
                    distance[next] = distance[cell] + 1;
                    queue.add(next);
                }
            }
        }
        return distance;
    }

    /** The distance from a cell to the nearest home other than the two given. */
    private static int nearestOther(int[][] distance, int cell, int skip, int alsoSkip) {
        int nearest = Integer.MAX_VALUE;
        for (int slot = 0; slot < distance.length; slot++) {
            if (slot != skip && slot != alsoSkip) {
                nearest = Math.min(nearest, distance[slot][cell]);
            }
        }
        return nearest;
    }
}
