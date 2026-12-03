package diplomacy.playerinterface;

import diplomacy.model.Power;
import java.awt.Color;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Turns the colour names powers carry (Power.colour) into the colours the GUI paints with. */
final class Palette {
    static final Color BOARD = new Color(0xF4F0E6);
    static final Color BORDER = new Color(0xB9B2A3);
    static final Color NEUTRAL = new Color(0xE3E0D8);
    static final Color INK = new Color(0x2B2B2B);
    static final Color GOOD = new Color(0x1E8E3E);
    static final Color BAD = new Color(0xC5221F);
    static final Color MUTED = new Color(0x6F6F6F);
    static final Color SELECTION = new Color(0xFFC400);

    private static final Map<String, Color> NAMED = new HashMap<>();

    static {
        NAMED.put("red", new Color(0xD7402F));
        NAMED.put("blue", new Color(0x2F6FD6));
        NAMED.put("gold", new Color(0xC99A12));
        NAMED.put("purple", new Color(0x8A3FC4));
        NAMED.put("green", new Color(0x2E9E4F));
        NAMED.put("teal", new Color(0x139AA3));
        NAMED.put("grey", new Color(0x808080));
    }

    private Palette() { }

    /** The full colour of a power: its units are painted in it. */
    static Color of(Power power) {
        if (power == null || power.getColour() == null) {
            return NAMED.get("grey");
        }
        String name = power.getColour().toLowerCase(Locale.ROOT);
        Color named = NAMED.get(name);
        if (named != null) {
            return named;
        }
        try {
            return Color.decode(name);
        } catch (NumberFormatException e) {
            return NAMED.get("grey");
        }
    }

    /** A pale version of a power's colour: the territories it controls are painted in it. */
    static Color tint(Power power) {
        return power == null ? NEUTRAL : mix(of(power), Color.WHITE, 0.62);
    }

    /** A dark version of a power's colour, for writing its name or the name of its land. Sand-brown for no power. */
    static Color ink(Power power) {
        return power == null ? new Color(0x6B5A3A) : mix(of(power), Color.BLACK, 0.3);
    }

    /** A very pale version of a power's colour, for marking the name of its land. Sand for no power. */
    static Color wash(Power power) {
        return power == null ? new Color(0xEFE6D0) : mix(of(power), Color.WHITE, 0.78);
    }

    /** The colour written as a hex string, for HTML labels. */
    static String hex(Color colour) {
        return String.format("#%02x%02x%02x", colour.getRed(), colour.getGreen(), colour.getBlue());
    }

    static Color mix(Color a, Color b, double shareOfB) {
        double shareOfA = 1.0 - shareOfB;
        return new Color((int) Math.round(a.getRed() * shareOfA + b.getRed() * shareOfB),
            (int) Math.round(a.getGreen() * shareOfA + b.getGreen() * shareOfB),
            (int) Math.round(a.getBlue() * shareOfA + b.getBlue() * shareOfB));
    }
}
