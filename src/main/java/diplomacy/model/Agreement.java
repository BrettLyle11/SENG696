package diplomacy.model;

import jade.content.Concept;

/**
 * A proposal that was accepted, with the turn it was made in and whether it has been kept
 * (Class 09). from is the proposer. For a SUPPORT agreement, to promised to support the move
 * described by support.
 *
 * <p>A broken agreement records who broke it (brokenBy), how (note) and when (brokenIn). Most
 * are broken by the orders of their turn and are judged when the turn is over. An alliance can
 * also be broken earlier: it obliges each ally to give the other the support it asks for, and
 * an ally that says no breaks it there and then, during the negotiation phase.
 */
public class Agreement implements Concept {
    private String id;
    private int turn;
    private Power from;
    private Power to;
    private Kind kind;
    private SupportRequest support;
    private Status status = Status.PENDING;
    /** The party that broke the agreement, or null if it was not broken or both parties broke it. */
    private Power brokenBy;
    /** How it was broken, in words, or null. */
    private String note;
    /** The phase it was broken in: NEGOTIATION for an ally refusing support, ORDER for a breach by the orders. */
    private Phase brokenIn;

    public Agreement() { }

    public Agreement(String id, int turn, Power from, Power to, Kind kind, SupportRequest support, Status status) {
        this.id = id;
        this.turn = turn;
        this.from = from;
        this.to = to;
        this.kind = kind;
        this.support = support;
        this.status = status;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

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

    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }

    public Power getBrokenBy() { return brokenBy; }
    public void setBrokenBy(Power brokenBy) { this.brokenBy = brokenBy; }

    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }

    public Phase getBrokenIn() { return brokenIn; }
    public void setBrokenIn(Phase brokenIn) { this.brokenIn = brokenIn; }

    /** True if the agreement was broken while it was still being negotiated around, not by the turn's orders. */
    public boolean wasBrokenInNegotiation() {
        return status == Status.BROKEN && brokenIn == Phase.NEGOTIATION;
    }

    /** True if the power is one of the two parties. */
    public boolean involves(Power power) {
        return power != null && (power.equals(from) || power.equals(to));
    }

    /** The other party, seen from one of the two. */
    public Power partnerOf(Power power) {
        return power.equals(from) ? to : from;
    }

    /** A copy, so one record can be handed to several reports without sharing state. */
    public Agreement copy() {
        Agreement copy = new Agreement(id, turn, from, to, kind, support, status);
        copy.brokenBy = brokenBy;
        copy.note = note;
        copy.brokenIn = brokenIn;
        return copy;
    }

    @Override
    public String toString() {
        return kind.label() + " between " + from + " and " + to + " (turn " + turn + ")"
            + (support == null ? "" : ", supporting " + support) + ": " + status
            + (note == null ? "" : " (" + note + ")");
    }
}
