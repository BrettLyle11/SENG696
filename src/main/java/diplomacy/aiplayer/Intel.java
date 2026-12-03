package diplomacy.aiplayer;

import diplomacy.model.Power;
import java.util.Locale;

/**
 * Something another power claimed in an inform (Class 06). Nothing checks a claim, so it is
 * kept with a weight: how far this AI Player trusted the sender when it arrived.
 */
public class Intel {
    private static final String[] BAD = {"attack", "invade", "betray", "broke", "break", "hostile", "enemy",
        "threat", "liar", "lying", "moving on", "move on", "against you"};
    private static final String[] GOOD = {"trust", "friend", "ally", "allies", "peace", "honest", "reliable", "kept"};

    private final Power sender;
    private final String subject;
    private final String claim;
    private final double weight;

    public Intel(Power sender, String subject, String claim, double weight) {
        this.sender = sender;
        this.subject = subject;
        this.claim = claim;
        this.weight = weight;
    }

    public Power getSender() { return sender; }

    public String getSubject() { return subject; }

    public String getClaim() { return claim; }

    public double getWeight() { return weight; }

    /** True if the claim speaks ill of its subject: an attack, a betrayal, a threat. */
    public boolean isWarning() {
        return mentions(BAD);
    }

    /** True if the claim speaks well of its subject. */
    public boolean isPraise() {
        return !isWarning() && mentions(GOOD);
    }

    /** True if the claim or its subject names the given text, for example a territory. */
    public boolean names(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        String needle = text.toLowerCase(Locale.ROOT);
        return claim.toLowerCase(Locale.ROOT).contains(needle) || subject.toLowerCase(Locale.ROOT).contains(needle);
    }

    private boolean mentions(String[] words) {
        String text = claim.toLowerCase(Locale.ROOT);
        for (String word : words) {
            if (text.contains(word)) {
                return true;
            }
        }
        return false;
    }
}
