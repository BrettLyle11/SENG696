package diplomacy.logger;

import diplomacy.model.Agreement;
import diplomacy.model.Kind;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.Status;
import diplomacy.model.SupportRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The accepted agreements of a game (Class 08; UC 04 step 2). Each agreement is logged once,
 * by its proposer, and the record names both parties, so a later breach can be attributed to
 * either side. A refused proposal is not an agreement and gets no record of its own. The one
 * refusal that matters is an ally refusing support, and that is recorded on the alliance it
 * breaks.
 */
public class AgreementLog {
    private final GameLogStore store;

    public AgreementLog(GameLogStore store) {
        this.store = store;
    }

    /**
     * Appends one agreement with status PENDING and returns it. If the same agreement is
     * already recorded the existing record is returned and nothing is added.
     */
    public Agreement append(int turn, Power from, Power to, Kind kind, SupportRequest support) {
        List<Agreement> all = store.readAll().getAgreements();
        for (Agreement existing : all) {
            if (existing.getTurn() == turn && existing.getFrom().equals(from) && existing.getTo().equals(to)
                    && existing.getKind() == kind && Objects.equals(existing.getSupport(), support)) {
                return existing;
            }
        }
        Agreement agreement = new Agreement("a" + (all.size() + 1), turn, from, to, kind, support, Status.PENDING);
        store.appendAgreement(agreement);
        return agreement;
    }

    /**
     * Records that an ally refused the support it was asked for. An alliance obliges each ally
     * to give that support, so the alliance the two made for the turn is marked BROKEN at
     * once, by the one that refused, and is no longer judged at the end of the turn. Returns
     * the alliance, or null if no alliance between the two is standing for the turn.
     */
    public Agreement breakAlliance(int turn, Power asker, Power refuser, String note) {
        for (Agreement agreement : store.readAll().getAgreements()) {
            if (agreement.getTurn() == turn && agreement.getKind() == Kind.ALLIANCE
                    && agreement.getStatus() == Status.PENDING && agreement.involves(asker)
                    && agreement.involves(refuser) && !asker.equals(refuser)) {
                agreement.setStatus(Status.BROKEN);
                agreement.setBrokenBy(refuser);
                agreement.setNote(note);
                agreement.setBrokenIn(Phase.NEGOTIATION);
                store.flush();
                return agreement;
            }
        }
        return null;
    }

    /** The agreements of a turn that were already broken during its negotiation phase. */
    public List<Agreement> brokenInNegotiation(int turn) {
        List<Agreement> broken = new ArrayList<>();
        for (Agreement agreement : store.readAll().getAgreements()) {
            if (agreement.getTurn() == turn && agreement.wasBrokenInNegotiation()) {
                broken.add(agreement);
            }
        }
        return broken;
    }

    /** The agreements made for a turn that have not been judged yet. An agreement is for the turn it was made in. */
    public List<Agreement> agreementsActive(int turn) {
        List<Agreement> active = new ArrayList<>();
        for (Agreement agreement : store.readAll().getAgreements()) {
            if (agreement.getTurn() == turn && agreement.getStatus() == Status.PENDING) {
                active.add(agreement);
            }
        }
        return active;
    }
}
