package diplomacy.ontology;

import jade.content.Predicate;

/** The Game Master tells the Player Interface that the negotiation phase of the turn has ended. */
public class Advanced implements Predicate {
    private int turn;

    public Advanced() { }

    public Advanced(int turn) { this.turn = turn; }

    public int getTurn() { return turn; }
    public void setTurn(int turn) { this.turn = turn; }
}
