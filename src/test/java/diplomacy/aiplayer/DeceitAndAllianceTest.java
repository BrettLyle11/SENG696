package diplomacy.aiplayer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import diplomacy.aiplayer.StrategicAssessmentTest.Board;
import diplomacy.model.Kind;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.Proposal;
import diplomacy.model.SupportRequest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * What an AI Player does with its promises on small hand-made boards: the pact a deceitful
 * personality makes only to break, the alliance that is made for the sake of a support and
 * followed by the request for it, and the support that is promised only if it can be given.
 */
class DeceitAndAllianceTest {
    private static final int TURN = 5;
    private static final Power RED = new Power("Avaria", "red", false);
    private static final Power BLUE = new Power("Brennmark", "blue", false);
    private static final Power GOLD = new Power("Castellane", "gold", false);
    private static final Power GREEN = new Power("Estovia", "green", false);

    private static final PersonalityProfile DIPLOMAT = new PersonalityProfile("Diplomat", 0.3, 0.9, 0.15, 0.3);
    private static final PersonalityProfile GUARDIAN = new PersonalityProfile("Guardian", 0.15, 0.8, 0.15, 0.1);
    private static final PersonalityProfile LOYALIST = new PersonalityProfile("Loyalist", 0.5, 0.98, 0.25, 0.4);
    private static final PersonalityProfile GAMBLER = new PersonalityProfile("Gambler", 0.7, 0.5, 0.3, 0.95);
    private static final PersonalityProfile OPPORTUNIST = new PersonalityProfile("Opportunist", 0.6, 0.2, 0.2, 0.6);
    private static final PersonalityProfile SCHEMER = new PersonalityProfile("Schemer", 0.6, 0.05, 0.15, 0.6);

    /** One power's private state on a hand-made board, as an AIPlayerAgent holds it. */
    private static final class Mind {
        final Power power;
        final PersonalityProfile profile;
        final MapSnapshot map;
        final GameStateTracker tracker = new GameStateTracker();
        final TrustManager trust = new TrustManager();
        final OrderPlanner planner;
        final Map<Power, Set<Kind>> asked = new HashMap<>();
        final Set<Power> declined = new HashSet<>();

        Mind(Power power, PersonalityProfile profile, MapSnapshot map) {
            this.power = power;
            this.profile = profile;
            this.map = map;
            this.planner = new OrderPlanner(profile);
            tracker.setSelf(power);
            trust.setSelf(power);
            tracker.onPhaseStart(Phase.NEGOTIATION, TURN, map);
        }

        /** The planner brought up to date, with the turn's victim settled, as the agent does it. */
        OrderPlanner assessed() {
            planner.assess(tracker.getBeliefs(), trust, trust.getActiveCommitments(TURN));
            if (!trust.hasChosenVictim(TURN)) {
                trust.setVictim(TURN, planner.worthDeceiving());
            }
            return planner;
        }

        /** What it would propose now, to the given powers. */
        List<Proposal> proposals(boolean opening, Power... others) {
            return ProposalInitiator.choose(power, Arrays.asList(others), tracker.getBeliefs(), trust, assessed(),
                profile, TURN, opening, asked, declined, Collections.<Proposal>emptySet());
        }

        /** Notes that a proposal went out, and what the answer was. */
        void answered(Proposal proposal, boolean accepted) {
            asked.computeIfAbsent(proposal.getTo(), k -> EnumSet.noneOf(Kind.class)).add(proposal.getKind());
            if (accepted) {
                trust.addCommitment(proposal.getTo(), proposal.getKind(), proposal.getSupport(), TURN, true);
            } else if (proposal.getKind() != Kind.SUPPORT) {
                declined.add(proposal.getTo());
            }
        }

        boolean accepts(Proposal proposal) {
            return ProposalEvaluator.accepts(proposal, power, tracker.getBeliefs(), trust, assessed(), profile, TURN);
        }

        /** The orders it gives, after weighing the promises it made this turn. */
        List<Order> orders() {
            tracker.onPhaseStart(Phase.ORDER, TURN, map);
            List<Commitment> commitments = trust.getActiveCommitments(TURN);
            planner.assess(tracker.getBeliefs(), trust, commitments);
            if (!commitments.isEmpty()) {
                planner.weighPromises(commitments);
                planner.assess(tracker.getBeliefs(), trust, commitments);
            }
            return planner.generateOrders();
        }
    }

    private static Proposal only(List<Proposal> proposals, Power to) {
        Proposal found = null;
        for (Proposal proposal : proposals) {
            if (proposal.getTo().equals(to)) {
                assertNull(found, "more than one proposal to " + to + ": " + proposals);
                found = proposal;
            }
        }
        return found;
    }

    // ----- deceit -----

    @Test
    void deceitIsWhatLoyaltyLeaves() {
        assertEquals(0.0, DIPLOMAT.getDeceit(), 1e-9);
        assertEquals(0.0, GAMBLER.getDeceit(), 1e-9, "a loyalty of a half is still none");
        assertEquals(0.6, OPPORTUNIST.getDeceit(), 1e-9);
        assertEquals(0.9, SCHEMER.getDeceit(), 1e-9);

        assertFalse(LOYALIST.wouldFeign(100.0), "a loyal personality never makes a false promise");
        assertTrue(SCHEMER.wouldFeign(4.0));
        assertFalse(OPPORTUNIST.wouldFeign(4.0), "the less deceitful, the more there must be to gain");
        assertTrue(OPPORTUNIST.wouldFeign(6.0));
        assertFalse(SCHEMER.wouldFeign(2.0), "nobody plays a trick for next to nothing");
    }

    /** Red's unit stands next to an empty supply centre of Blue's. Blue's own unit is one border further on. */
    private static MapSnapshot anOpenCentre() {
        return new Board().centres(RED, "r1").centres(BLUE, "b1", "b2").centres(null, "n1", "n2", "n3", "n4")
            .unit(RED, "r1").unit(BLUE, "b2").borders("r1-b1", "b1-b2").at(TURN - 1);
    }

    @Test
    void aDeceitfulPowerOffersItsVictimAPactAndBreaksIt() {
        Mind red = new Mind(RED, SCHEMER, anOpenCentre());

        List<Proposal> proposals = red.proposals(true, BLUE);
        assertEquals(BLUE, red.trust.getVictim(TURN), "Blue's open supply centre makes it the power to trick");
        Proposal offer = only(proposals, BLUE);
        assertNotNull(offer, "the victim is offered a pact");
        assertEquals(Kind.NON_AGGRESSION, offer.getKind());

        red.answered(offer, true);
        Commitment pact = red.trust.getActiveCommitments(TURN).get(0);
        assertTrue(pact.isFeigned(), "the pact was made only to be broken");
        assertTrue(red.proposals(false, BLUE).isEmpty(), "and nothing more is asked of the victim");

        assertEquals(Arrays.asList(Order.move("r1", "b1")), red.orders(), "it walks into the centre it promised to leave alone");
        assertFalse(pact.isHonoured());
        assertTrue(red.trust.brokeFaithRecently(BLUE, TURN + 1), "and knows better than to try the same again at once");
        assertFalse(red.trust.brokeFaithRecently(BLUE, TURN + 4));
    }

    @Test
    void aLoyalPowerOnTheSameBoardKeepsThePactItMakes() {
        Mind red = new Mind(RED, LOYALIST, anOpenCentre());

        red.proposals(true, BLUE);
        assertNull(red.trust.getVictim(TURN), "a loyal personality tricks nobody");
        Commitment pact = red.trust.addCommitment(BLUE, Kind.NON_AGGRESSION, null, TURN, true);
        assertFalse(pact.isFeigned());

        assertEquals(Arrays.asList(Order.hold("r1")), red.orders(), "the open centre is left alone");
        assertTrue(pact.isHonoured());
    }

    @Test
    void theVictimsOwnOfferIsAcceptedAndNotMeant() {
        // This personality asks so much of an offer that it would accept none on its merits.
        PersonalityProfile choosy = new PersonalityProfile("Choosy schemer", 0.6, 0.05, 0.99, 0.6);
        Proposal offer = new Proposal("p", BLUE, RED, Kind.NON_AGGRESSION, null);

        Mind red = new Mind(RED, choosy, anOpenCentre());
        assertTrue(red.accepts(offer), "it says yes to the power it means to trick");
        assertTrue(ProposalEvaluator.feigns(offer, red.trust, TURN));
        assertTrue(red.trust.addCommitment(BLUE, Kind.NON_AGGRESSION, null, TURN, false).isFeigned());

        // The same personality with nothing to gain from Blue: Blue's centre is out of reach.
        MapSnapshot outOfReach = new Board().centres(RED, "r1").centres(BLUE, "b1", "b2").centres(null, "n1", "n2", "n3", "n4")
            .unit(RED, "r1").unit(BLUE, "b2").borders("r1-x", "x-y", "y-b1", "b1-b2").at(TURN - 1);
        Mind unmoved = new Mind(RED, choosy, outOfReach);
        assertFalse(unmoved.accepts(offer), "without a trick to play, the offer is judged on its merits");
        assertNull(unmoved.trust.getVictim(TURN));
    }

    // ----- alliances and the support they are for -----

    /**
     * Red's unit and Gold's unit both border a supply centre that Green holds with a unit. If
     * goldBorders is false, Gold's unit stands next to Red's instead and cannot help.
     */
    private static MapSnapshot aCentreToTakeTogether(boolean goldBorders) {
        return new Board().centres(RED, "r1").centres(GREEN, "g1", "g2").centres(GOLD, "o1").centres(null, "n1", "n2", "n3", "n4")
            .unit(RED, "r1").unit(GREEN, "g1").unit(GOLD, "o1")
            .borders("r1-g1", goldBorders ? "o1-g1" : "o1-r1", "g1-g2").at(TURN - 1);
    }

    @Test
    void anAllianceIsProposedWhereSupportIsWantedAndTheRequestFollows() {
        Mind red = new Mind(RED, DIPLOMAT, aCentreToTakeTogether(true));

        List<Proposal> opening = red.proposals(true, GREEN, GOLD);
        Proposal alliance = only(opening, GOLD);
        assertNotNull(alliance, "Gold can help take Green's centre: " + opening);
        assertEquals(Kind.ALLIANCE, alliance.getKind());
        assertNull(only(opening, GREEN), "and Green is not offered peace while an attack on it is being arranged");

        red.answered(alliance, true);
        Proposal request = only(red.proposals(false, GREEN, GOLD), GOLD);
        assertNotNull(request, "the alliance is followed by the request it was made for");
        assertEquals(Kind.SUPPORT, request.getKind());
        assertEquals(new SupportRequest("r1", "g1", TURN), request.getSupport());

        red.answered(request, true);
        assertEquals(Arrays.asList(Order.move("r1", "g1")), red.orders(), "and Red makes the move it asked support for");
    }

    @Test
    void noAllianceIsProposedWhereTheOtherPowerCannotHelp() {
        Mind red = new Mind(RED, DIPLOMAT, aCentreToTakeTogether(false));

        for (Proposal proposal : red.proposals(true, GREEN, GOLD)) {
            assertFalse(proposal.getKind() == Kind.ALLIANCE, "an alliance with nothing to do together: " + proposal);
        }
        assertEquals(0.0, red.assessed().helpFrom(GOLD, new HashMap<String, String>(), Collections.<Power>emptySet()), 1e-9);
    }

    /** Red holds its supply centre with one unit. Two of Blue's units and one of Gold's stand next to it. */
    private static MapSnapshot aCentreUnderThreat() {
        return new Board().centres(RED, "r1").centres(BLUE, "b9").centres(GOLD, "o9").centres(null, "n1", "n2", "n3", "n4")
            .unit(RED, "r1").unit(BLUE, "a").unit(BLUE, "b").unit(GOLD, "o1")
            .borders("r1-a", "r1-b", "r1-o1", "a-b9", "b-b9", "o1-o9").at(TURN - 1);
    }

    @Test
    void peaceIsSoughtFirstAndAnAllyToHelpHoldOnlyIfThatFails() {
        Mind red = new Mind(RED, GUARDIAN, aCentreUnderThreat());

        List<Proposal> opening = red.proposals(true, BLUE, GOLD);
        Proposal toBlue = only(opening, BLUE);
        assertNotNull(toBlue, "the power that threatens is offered peace: " + opening);
        assertEquals(Kind.NON_AGGRESSION, toBlue.getKind());
        for (Proposal proposal : opening) {
            assertFalse(proposal.getKind() == Kind.ALLIANCE, "no ally is sought before peace has been tried: " + proposal);
        }

        // While peace with Blue is still hoped for, Gold's help against Blue counts for nothing.
        OrderPlanner planner = red.assessed();
        Map<String, String> nothingAsked = new HashMap<>();
        assertEquals(0.0, planner.helpFrom(GOLD, nothingAsked, Collections.singleton(BLUE)), 1e-9);
        assertTrue(planner.helpFrom(GOLD, nothingAsked, Collections.<Power>emptySet()) > 1.0,
            "once it is not, Gold's unit beside the centre is worth asking for");
    }

    @Test
    void whenPeaceIsRefusedAnAllyIsSoughtToHelpHold() {
        Mind red = new Mind(RED, GUARDIAN, aCentreUnderThreat());
        // Blue has turned down a pact this turn, and Gold has not been approached yet.
        red.answered(new Proposal(null, RED, BLUE, Kind.NON_AGGRESSION, null), false);

        Proposal alliance = only(red.proposals(false, BLUE, GOLD), GOLD);
        assertNotNull(alliance, "Gold's unit stands next to the centre Blue threatens");
        assertEquals(Kind.ALLIANCE, alliance.getKind());

        red.answered(alliance, true);
        Proposal request = only(red.proposals(false, BLUE, GOLD), GOLD);
        assertNotNull(request, "the ally is asked to help hold the centre");
        assertEquals(Kind.SUPPORT, request.getKind());
        assertTrue(request.getSupport().isHold());
        assertEquals("r1", request.getSupport().getMoverTerritoryId());

        red.answered(request, true);
        assertEquals(Arrays.asList(Order.hold("r1")), red.orders(), "and the unit stays where the support will find it");
    }

    // ----- promises that can be kept -----

    /**
     * Gold and Blue each have a unit beside a different supply centre of Green's, and Red's
     * one unit borders both centres: it could support either attack, but not both.
     */
    private static MapSnapshot twoAttacksOneSupporter() {
        return new Board().centres(RED, "r1").centres(GREEN, "t1", "t2", "g9").centres(GOLD, "o1").centres(BLUE, "b1")
            .centres(null, "n1", "n2", "n3", "n4")
            .unit(RED, "r1").unit(GOLD, "o1").unit(BLUE, "b1").unit(GREEN, "t1").unit(GREEN, "t2")
            .borders("r1-t1", "r1-t2", "o1-t1", "b1-t2", "t1-g9", "t2-g9").at(TURN - 1);
    }

    @Test
    void aUnitIsNotPromisedToTwoMoves() {
        Mind red = new Mind(RED, DIPLOMAT, twoAttacksOneSupporter());
        SupportRequest forGold = new SupportRequest("o1", "t1", TURN);
        SupportRequest forBlue = new SupportRequest("b1", "t2", TURN);

        assertTrue(red.assessed().wouldGive(forGold, GOLD));
        assertTrue(red.assessed().wouldGive(forBlue, BLUE), "either could be promised");

        red.trust.addCommitment(GOLD, Kind.SUPPORT, forGold, TURN, false);
        assertFalse(red.assessed().wouldGive(forBlue, BLUE), "but not both: the one unit is spoken for");
        assertFalse(red.accepts(new Proposal("p", BLUE, RED, Kind.SUPPORT, forBlue)));

        assertEquals(Arrays.asList(Order.supportMove("r1", "o1", "t1")), red.orders(), "and the promise made is kept");
    }

    @Test
    void anAllysRequestOutweighsAPactWithThePowerToBeAttacked() {
        SupportRequest forGold = new SupportRequest("o1", "t1", TURN);

        // With only a pact with Green, Red will not help anyone attack Green.
        Mind neutral = new Mind(RED, DIPLOMAT, twoAttacksOneSupporter());
        neutral.trust.addCommitment(GREEN, Kind.NON_AGGRESSION, null, TURN, true);
        assertTrue(neutral.assessed().againstAFriend(forGold, GOLD));
        assertFalse(neutral.accepts(new Proposal("p", GOLD, RED, Kind.SUPPORT, forGold)));

        // Allied with Gold as well, the alliance weighs more: the support is given and the pact gives way.
        Mind ally = new Mind(RED, DIPLOMAT, twoAttacksOneSupporter());
        Commitment pact = ally.trust.addCommitment(GREEN, Kind.NON_AGGRESSION, null, TURN, true);
        ally.trust.addCommitment(GOLD, Kind.ALLIANCE, null, TURN, false);
        assertTrue(ally.accepts(new Proposal("p", GOLD, RED, Kind.SUPPORT, forGold)), "an ally is owed the support it asks for");
        ally.trust.addCommitment(GOLD, Kind.SUPPORT, forGold, TURN, false);

        assertEquals(Arrays.asList(Order.supportMove("r1", "o1", "t1")), ally.orders());
        assertFalse(pact.isHonoured(), "the lesser pact is the one that is broken");
    }

    @Test
    void anAllianceIsNotEnteredByAPowerThatCouldNotGiveTheSupportItWouldBeAskedFor() {
        // Red is already allied with Green, whose centre Gold would want Red's help to take.
        Mind red = new Mind(RED, DIPLOMAT, twoAttacksOneSupporter());
        red.trust.addCommitment(GREEN, Kind.ALLIANCE, null, TURN, true);

        assertFalse(red.assessed().couldServe(GOLD), "Gold's only use for Red is against Red's ally");
        assertFalse(red.accepts(new Proposal("p", GOLD, RED, Kind.ALLIANCE, null)),
            "so Red does not enter an alliance it would have to break");
    }
}
