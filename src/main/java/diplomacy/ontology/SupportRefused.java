package diplomacy.ontology;

import diplomacy.model.Power;
import diplomacy.model.SupportRequest;
import jade.content.Predicate;

/**
 * A power tells the Logger that its ally refused the support it asked for. An alliance obliges
 * each ally to give that support, so the Logger records the alliance as broken by the one that
 * refused. from is the power that asked, to the ally that said no, and support what was asked.
 */
public class SupportRefused implements Predicate {
    private int turn;
    private Power from;
    private Power to;
    private SupportRequest support;

    public SupportRefused() { }

    public SupportRefused(int turn, Power from, Power to, SupportRequest support) {
        this.turn = turn;
        this.from = from;
        this.to = to;
        this.support = support;
    }

    public int getTurn() { return turn; }
    public void setTurn(int turn) { this.turn = turn; }

    public Power getFrom() { return from; }
    public void setFrom(Power from) { this.from = from; }

    public Power getTo() { return to; }
    public void setTo(Power to) { this.to = to; }

    public SupportRequest getSupport() { return support; }
    public void setSupport(SupportRequest support) { this.support = support; }
}
