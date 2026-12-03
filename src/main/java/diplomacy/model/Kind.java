package diplomacy.model;

/** The agreements two powers can make. */
public enum Kind {
    ALLIANCE, NON_AGGRESSION, SUPPORT;

    /** A short label for the GUI and the logs. */
    public String label() {
        switch (this) {
            case ALLIANCE: return "alliance";
            case NON_AGGRESSION: return "non-aggression pact";
            default: return "support";
        }
    }
}
