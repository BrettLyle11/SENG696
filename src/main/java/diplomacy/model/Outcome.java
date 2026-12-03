package diplomacy.model;

/** What became of an order when the turn was adjudicated. */
public enum Outcome {
    /** The order was carried out. */
    SUCCESS,
    /** A move that failed, so the unit stays where it was. */
    BOUNCE,
    /** The unit lost the fight for its territory and was destroyed. */
    DISLODGED,
    /** A support that did not count, for example because it was cut. */
    VOID
}
