package diplomacy.ontology;

import diplomacy.model.Kind;
import diplomacy.model.Power;
import diplomacy.model.SupportRequest;
import jade.content.Predicate;

/**
 * The proposer tells the Logger that the other power accepted its proposal, so the Logger
 * records the agreement. from is the proposer; support is present for SUPPORT only.
 */
public class AgreementReached implements Predicate {
    private int turn;
    private Power from;
    private Power to;
    private Kind kind;
    private SupportRequest support;

    public AgreementReached() { }

    public AgreementReached(int turn, Power from, Power to, Kind kind, SupportRequest support) {
        this.turn = turn;
        this.from = from;
        this.to = to;
        this.kind = kind;
        this.support = support;
    }

    public int getTurn() { return turn; }
    public void setTurn(int turn) { this.turn = turn; }

    public Power getFrom() { return from; }
    public void setFrom(Power from) { this.from = from; }

    public Power getTo() { return to; }
    public void setTo(Power to) { this.to = to; }

    public Kind getKind() { return kind; }
    public void setKind(Kind kind) { this.kind = kind; }

    public SupportRequest getSupport() { return support; }
    public void setSupport(SupportRequest support) { this.support = support; }
}
