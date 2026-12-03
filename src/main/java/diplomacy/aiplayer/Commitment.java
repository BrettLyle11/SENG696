package diplomacy.aiplayer;

import diplomacy.model.Agreement;
import diplomacy.model.Power;

/**
 * A promise this AI Player is party to (Class 06): the agreement, the other party, and the
 * turn it is for. honour is the AI Player's own decision, made in the order phase, whether to
 * keep the promise or break it.
 *
 * <p>A feigned promise is one made only to be broken: the AI Player agreed to it to put the
 * other party off its guard. It is not meant to be kept from the moment it is made.
 */
public class Commitment {
    private final Agreement agreement;
    private final Power partner;
    private final int turn;
    private boolean honour = true;
    private boolean feigned;

    public Commitment(Agreement agreement, Power partner, int turn) {
        this.agreement = agreement;
        this.partner = partner;
        this.turn = turn;
    }

    public Agreement getAgreement() { return agreement; }

    public Power getPartner() { return partner; }

    public int getTurn() { return turn; }

    /** True while the AI Player means to keep this promise. */
    public boolean isHonoured() { return honour; }

    public void setHonour(boolean honour) { this.honour = honour; }

    /** True if the AI Player made this promise meaning to break it. */
    public boolean isFeigned() { return feigned; }

    /** Marks the promise as made to deceive. Such a promise is not meant to be kept. */
    public void setFeigned(boolean feigned) {
        this.feigned = feigned;
        if (feigned) {
            honour = false;
        }
    }

    @Override
    public String toString() {
        return agreement.getKind().label() + " with " + partner
            + (feigned ? " (feigned)" : honour ? "" : " (to be broken)");
    }
}
