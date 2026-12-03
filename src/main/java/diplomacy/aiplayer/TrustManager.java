package diplomacy.aiplayer;

import diplomacy.model.Agreement;
import diplomacy.model.Kind;
import diplomacy.model.Power;
import diplomacy.model.Status;
import diplomacy.model.SupportRequest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * An AI Player's trust in every other power and the record of its commitments (Class 06).
 * Trust is a score from 0 to 1 that starts in the middle. It rises when a power accepts a
 * proposal or keeps an agreement, falls a little when a proposal is refused, and falls
 * sharply when a power breaks an agreement or moves against this one.
 *
 * <p>It also remembers whom, if anyone, the AI Player means to trick in a turn. Whatever is
 * agreed with that power in that turn is recorded as feigned.
 */
public class TrustManager {
    static final double NEUTRAL = 0.5;
    private static final double ACCEPTED = 0.04;
    private static final double REJECTED = -0.03;
    private static final double KEPT = 0.08;
    private static final double BETRAYED = -0.35;
    private static final double BROKE_IT_MYSELF = -0.05;
    private static final double ATTACKED = -0.12;
    /** For this many turns after breaking faith with a power, it is not worth trying to trick it again. */
    private static final int ONCE_BITTEN = 3;

    private final Map<Power, Double> trust = new HashMap<>();
    private final List<Commitment> commitments = new ArrayList<>();
    /** The last turn in which this AI Player chose to break a promise to each power. */
    private final Map<Power, Integer> faithBroken = new HashMap<>();
    private Power self;
    private Power victim;
    private int victimTurn = -1;

    public void setSelf(Power self) {
        this.self = self;
    }

    /** How far this AI Player trusts a power, from 0 (not at all) to 1 (completely). */
    public double getTrust(Power p) {
        return trust.getOrDefault(p, NEUTRAL);
    }

    /** The commitments made for a turn. An agreement is for the turn it was made in. */
    public List<Commitment> getActiveCommitments(int turn) {
        List<Commitment> active = new ArrayList<>();
        for (Commitment commitment : commitments) {
            if (commitment.getTurn() == turn) {
                active.add(commitment);
            }
        }
        return active;
    }

    /**
     * Records a commitment to another power.
     *
     * @param proposedByMe true if this AI Player was the proposer and the partner accepted
     */
    public Commitment addCommitment(Power partner, Kind kind, SupportRequest support, int turn, boolean proposedByMe) {
        Agreement agreement = new Agreement("c" + (commitments.size() + 1), turn, proposedByMe ? self : partner,
            proposedByMe ? partner : self, kind, support, Status.PENDING);
        Commitment commitment = new Commitment(agreement, partner, turn);
        // Whatever is agreed with the power being tricked this turn is agreed only for show.
        commitment.setFeigned(partner.equals(getVictim(turn)));
        commitments.add(commitment);
        return commitment;
    }

    /**
     * Settles whom this AI Player means to trick in a turn: the power it will make promises to
     * that it does not mean to keep. Null if it means to trick nobody. It is settled once, at
     * the start of the turn's negotiation, and stands for the turn.
     */
    public void setVictim(int turn, Power victim) {
        this.victimTurn = turn;
        this.victim = victim;
    }

    /** True once it has been settled whom, if anyone, to trick in the turn. */
    public boolean hasChosenVictim(int turn) {
        return victimTurn == turn;
    }

    /** The power this AI Player means to trick in the turn, or null. */
    public Power getVictim(int turn) {
        return victimTurn == turn ? victim : null;
    }

    /** This AI Player has decided to break a promise it made to the power for the turn. */
    public void noteBrokenFaith(Power partner, int turn) {
        faithBroken.merge(partner, turn, Math::max);
    }

    /** True if this AI Player broke a promise to the power so lately that it would not be believed again. */
    public boolean brokeFaithRecently(Power partner, int turn) {
        Integer last = faithBroken.get(partner);
        return last != null && turn - last <= ONCE_BITTEN;
    }

    /** True if a non-aggression pact or an alliance with the power was agreed for the turn. */
    public boolean hasPact(Power partner, int turn) {
        return find(partner, turn, Kind.NON_AGGRESSION) != null || hasAlliance(partner, turn);
    }

    /** True if an alliance with the power was agreed for the turn and still stands. */
    public boolean hasAlliance(Power partner, int turn) {
        return find(partner, turn, Kind.ALLIANCE) != null;
    }

    /** The alliance with the power for the turn, or null if there is none or it has been broken. */
    public Commitment alliance(Power partner, int turn) {
        return find(partner, turn, Kind.ALLIANCE);
    }

    private Commitment find(Power partner, int turn, Kind kind) {
        for (Commitment commitment : commitments) {
            if (commitment.getTurn() == turn && commitment.getPartner().equals(partner)
                    && commitment.getAgreement().getKind() == kind) {
                return commitment;
            }
        }
        return null;
    }

    /**
     * Updates trust from the Logger's report of which agreements were kept and which were
     * broken. A broken agreement counts against the partner unless this AI Player itself chose
     * to break a promise to that partner in the turn. Returns the powers that betrayed it.
     */
    public List<Power> onAgreementEvaluated(int turn, List<Agreement> kept, List<Agreement> broken) {
        List<Power> betrayers = new ArrayList<>();
        for (Agreement agreement : kept) {
            if (agreement.involves(self)) {
                adjust(agreement.partnerOf(self), KEPT);
            }
        }
        for (Agreement agreement : broken) {
            // One broken during negotiation was taken into account when it happened.
            if (!agreement.involves(self) || agreement.wasBrokenInNegotiation()) {
                continue;
            }
            Power partner = agreement.partnerOf(self);
            // The Logger says who broke it. If it does not, or both did, this AI Player goes by
            // whether it chose to break a promise to that partner itself.
            boolean byMe = agreement.getBrokenBy() != null ? self.equals(agreement.getBrokenBy())
                : brokeFaithWith(partner, turn) || agreement.getBrokenIn() != null;
            if (byMe) {
                adjust(partner, BROKE_IT_MYSELF);
            } else {
                adjust(partner, BETRAYED);
                if (!betrayers.contains(partner)) {
                    betrayers.add(partner);
                }
            }
        }
        for (Iterator<Commitment> it = commitments.iterator(); it.hasNext();) {
            if (it.next().getTurn() <= turn) {
                it.remove();
            }
        }
        return betrayers;
    }

    private boolean brokeFaithWith(Power partner, int turn) {
        for (Commitment commitment : commitments) {
            if (commitment.getTurn() == turn && commitment.getPartner().equals(partner) && !commitment.isHonoured()) {
                return true;
            }
        }
        return false;
    }

    /** Notes the answer to a proposal, whichever side made it: acceptance builds trust, refusal costs a little. */
    public void notify(Power p, boolean accepted) {
        adjust(p, accepted ? ACCEPTED : REJECTED);
    }

    /**
     * An agreement with a partner was broken during the negotiation phase: one ally refused the
     * other support, which ends their alliance at once. The commitment is dropped, since
     * neither side is bound by a broken alliance, and trust in the partner falls: sharply if
     * the partner was the one that refused, a little if this AI Player was. Returns true if
     * the partner broke it.
     */
    public boolean onBrokenInNegotiation(Agreement agreement) {
        Power partner = agreement.partnerOf(self);
        boolean byPartner = !self.equals(agreement.getBrokenBy());
        adjust(partner, byPartner ? BETRAYED : BROKE_IT_MYSELF);
        for (Iterator<Commitment> it = commitments.iterator(); it.hasNext();) {
            Commitment commitment = it.next();
            if (commitment.getTurn() == agreement.getTurn() && commitment.getPartner().equals(partner)
                    && commitment.getAgreement().getKind() == agreement.getKind()) {
                it.remove();
            }
        }
        return byPartner;
    }

    /** A power ordered its units against this power's territory. */
    public void onHostility(Power p, int orders) {
        adjust(p, Math.max(-0.3, ATTACKED * orders));
    }

    /** Moves trust in a power by a claim another power made about it, already scaled by trust in the claimant. */
    public void onHearsay(Power p, double delta) {
        if (!Objects.equals(p, self)) {
            adjust(p, delta);
        }
    }

    /** Forgets everything, ready for a new game. */
    public void reset() {
        trust.clear();
        commitments.clear();
        faithBroken.clear();
        victim = null;
        victimTurn = -1;
        self = null;
    }

    private void adjust(Power p, double delta) {
        trust.put(p, Math.max(0.0, Math.min(1.0, getTrust(p) + delta)));
    }
}
