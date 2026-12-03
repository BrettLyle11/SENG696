package diplomacy.model;

import java.util.ArrayList;
import java.util.List;

/**
 * The six powers of a game. The setup screen offers these names for the human to choose from,
 * and the Game Master checks a GameConfig against them.
 */
public final class Powers {
    /** The number of powers in every game: five AI Players and one human. */
    public static final int COUNT = 6;

    private static final String[][] ROSTER = {
        {"Avaria", "red"},
        {"Brennmark", "blue"},
        {"Castellane", "gold"},
        {"Drakmoor", "purple"},
        {"Estovia", "green"},
        {"Fjorland", "teal"},
    };

    private Powers() { }

    /** The names of the six powers, in roster order. */
    public static List<String> names() {
        List<String> names = new ArrayList<>();
        for (String[] row : ROSTER) {
            names.add(row[0]);
        }
        return names;
    }

    /** True if the name is one of the six powers. */
    public static boolean isPower(String name) {
        return colourOf(name) != null;
    }

    /** The colour a power is drawn in, or null if the name is not a power. */
    public static String colourOf(String name) {
        for (String[] row : ROSTER) {
            if (row[0].equals(name)) {
                return row[1];
            }
        }
        return null;
    }

    /** Builds the six powers for a game in which humanPower is played by the human. */
    public static List<Power> forGame(String humanPower) {
        List<Power> powers = new ArrayList<>();
        for (String[] row : ROSTER) {
            powers.add(new Power(row[0], row[1], row[0].equals(humanPower)));
        }
        return powers;
    }

    /** Builds one power of the roster, or returns null if the name is not a power. */
    public static Power create(String name, boolean isHuman) {
        String colour = colourOf(name);
        return colour == null ? null : new Power(name, colour, isHuman);
    }
}
