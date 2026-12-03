package diplomacy.aiplayer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import diplomacy.model.Agreement;
import diplomacy.model.Kind;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.Status;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** How an AI Player takes an alliance that ends during negotiation because an ally refused support. */
class TrustManagerTest {
    private static final Power SELF = new Power("Avaria", "red", false);
    private static final Power ALLY = new Power("Brennmark", "blue", false);

    private TrustManager trust;

    @BeforeEach
    void allyWithBrennmark() {
        trust = new TrustManager();
        trust.setSelf(SELF);
        trust.addCommitment(ALLY, Kind.ALLIANCE, null, 3, true);
        assertTrue(trust.hasAlliance(ALLY, 3));
        assertTrue(trust.hasPact(ALLY, 3), "an alliance includes keeping the peace");
    }

    private static Agreement brokenBy(Power refuser) {
        Agreement alliance = new Agreement("a1", 3, SELF, ALLY, Kind.ALLIANCE, null, Status.BROKEN);
        alliance.setBrokenBy(refuser);
        alliance.setNote(refuser.getName() + " refused to give support");
        alliance.setBrokenIn(Phase.NEGOTIATION);
        return alliance;
    }

    @Test
    void anAllyThatRefusesSupportIsNoLongerAnAllyAndIsTrustedMuchLess() {
        double before = trust.getTrust(ALLY);

        assertTrue(trust.onBrokenInNegotiation(brokenBy(ALLY)), "the partner broke it");

        assertFalse(trust.hasAlliance(ALLY, 3), "neither side is bound by a broken alliance");
        assertFalse(trust.hasPact(ALLY, 3));
        assertTrue(trust.getActiveCommitments(3).isEmpty());
        assertTrue(trust.getTrust(ALLY) < before - 0.3, "being refused by an ally is a betrayal");
    }

    @Test
    void refusingAnAllyMyselfEndsTheAllianceToo() {
        double before = trust.getTrust(ALLY);

        assertFalse(trust.onBrokenInNegotiation(brokenBy(SELF)), "this power broke it, not the partner");

        assertFalse(trust.hasAlliance(ALLY, 3));
        assertTrue(trust.getTrust(ALLY) < before, "the partner will not take it kindly");
        assertTrue(trust.getTrust(ALLY) > before - 0.1, "but it was not the partner's doing");
    }

    @Test
    void aPactWithTheSamePowerOutlivesTheAlliance() {
        trust.addCommitment(ALLY, Kind.NON_AGGRESSION, null, 3, false);

        trust.onBrokenInNegotiation(brokenBy(ALLY));

        assertFalse(trust.hasAlliance(ALLY, 3));
        assertTrue(trust.hasPact(ALLY, 3), "only the alliance was broken");
    }

    @Test
    void theBreachIsNotCountedAgainWhenTheTurnIsReported() {
        Agreement alliance = brokenBy(ALLY);
        trust.onBrokenInNegotiation(alliance);
        double after = trust.getTrust(ALLY);

        // The turn's report lists the alliance among the broken agreements once more.
        List<Power> betrayers = trust.onAgreementEvaluated(3, new ArrayList<>(), new ArrayList<>(Arrays.asList(alliance)));

        assertEquals(after, trust.getTrust(ALLY), 1e-9);
        assertTrue(betrayers.isEmpty());
    }
}
