package diplomacy.model;

import jade.content.Concept;

/**
 * An agreement one power has offered another and is still waiting on (Class 09). Each power
 * tracks its own; the offer itself is sent as FormAgreement.
 */
public class Proposal implements Concept {
    private String id;
    private Power from;
    private Power to;
    private Kind kind;
    private SupportRequest support;

    public Proposal() { }

    public Proposal(String id, Power from, Power to, Kind kind, SupportRequest support) {
        this.id = id;
        this.from = from;
        this.to = to;
        this.kind = kind;
        this.support = support;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public Power getFrom() { return from; }
    public void setFrom(Power from) { this.from = from; }

    public Power getTo() { return to; }
    public void setTo(Power to) { this.to = to; }

    public Kind getKind() { return kind; }
    public void setKind(Kind kind) { this.kind = kind; }

    public SupportRequest getSupport() { return support; }
    public void setSupport(SupportRequest support) { this.support = support; }

    @Override
    public String toString() {
        return from + " proposes " + kind.label() + " to " + to + (support == null ? "" : " for " + support);
    }
}
