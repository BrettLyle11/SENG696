package diplomacy.gamemaster;

/** The states the TurnController moves a game through (Class 05). */
public enum TurnState {
    WAIT_FOR_START,
    NEGOTIATION,
    ORDER,
    ADJUDICATE,
    ADJUST_UNITS,
    PUBLISH,
    CHECK_WINNER,
    GAME_OVER
}
