package diplomacy.model;

/** Where an agreement stands: PENDING until the Logger has judged its turn, then KEPT or BROKEN. */
public enum Status {
    PENDING, KEPT, BROKEN
}
