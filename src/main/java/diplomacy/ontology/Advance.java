package diplomacy.ontology;

import diplomacy.model.Phase;
import jade.content.AgentAction;

/**
 * The Player Interface asks the Game Master to end the negotiation phase of the turn.
 * Answered with Advanced or NotAllowed.
 */
public class Advance implements AgentAction {
    private Phase phase;
    private int turn;

    public Advance() { }

    public Advance(Phase phase, int turn) {
        this.phase = phase;
        this.turn = turn;
    }

    public Phase getPhase() { return phase; }
    public void setPhase(Phase phase) { this.phase = phase; }

    public int getTurn() { return turn; }
    public void setTurn(int turn) { this.turn = turn; }
}
