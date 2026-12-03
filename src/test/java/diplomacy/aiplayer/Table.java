package diplomacy.aiplayer;

import diplomacy.gamemaster.Adjudicator;
import diplomacy.gamemaster.GameSetup;
import diplomacy.gamemaster.MapModel;
import diplomacy.gamemaster.UnitAdjuster;
import diplomacy.gamemaster.WinChecker;
import diplomacy.model.Agreement;
import diplomacy.model.GameConfig;
import diplomacy.model.Kind;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.OrderType;
import diplomacy.model.PersonalityAssignment;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.Powers;
import diplomacy.model.Proposal;
import diplomacy.model.Status;
import diplomacy.model.TurnResult;
import diplomacy.model.Unit;
import diplomacy.nationpower.OrderValidator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Six AI Players around one table, without any messaging: each turn they negotiate, give
 * orders, have them adjudicated and are told which agreements were kept. It stands in for the
 * agents, the Game Master and the Logger, and uses the same decision code as they do, so whole
 * games can be played in a moment and counted.
 */
final class Table {
    /** One power's private state, as an AIPlayerAgent holds it. */
    static final class Mind {
        final Power power;
        final PersonalityProfile profile;
        final GameStateTracker tracker = new GameStateTracker();
        final TrustManager trust = new TrustManager();
        final OrderPlanner planner;
        final Map<Power, Set<Kind>> asked = new HashMap<>();
        final Set<Power> declined = new HashSet<>();

        Mind(Power power, PersonalityProfile profile) {
            this.power = power;
            this.profile = profile;
            this.planner = new OrderPlanner(profile);
            tracker.setSelf(power);
            trust.setSelf(power);
        }

        Beliefs beliefs() {
            return tracker.getBeliefs();
        }

        /** The planner, brought up to date, as AIPlayerAgent.assessedPlanner() does. */
        OrderPlanner assessed(int turn) {
            planner.assess(beliefs(), trust, trust.getActiveCommitments(turn));
            if (!trust.hasChosenVictim(turn)) {
                trust.setVictim(turn, planner.worthDeceiving());
            }
            return planner;
        }
    }

    /** What happened in the games played, added up. */
    static final class Tally {
        int games;
        int turns;
        int pactsOffered;
        int pactsMade;
        int alliancesOffered;
        int alliancesMade;
        /** Alliances in whose turn one ally asked the other for support. */
        int alliancesWithARequest;
        int supportAsked;
        int supportAgreed;
        int supportGiven;
        int refusedByAnAlly;
        int pactsBroken;
        int feigned;
        int feignedAndBroken;
        /** Why support that was asked for or promised did not come, counted by reason. */
        final Map<String, Integer> why = new java.util.TreeMap<>();
        final Map<String, Integer> wins = new LinkedHashMap<>();
        final Map<String, Integer> centres = new LinkedHashMap<>();

        double perGame(int count) {
            return games == 0 ? 0.0 : (double) count / games;
        }

        @Override
        public String toString() {
            return String.format("%d games, %.1f turns each. Per game: pacts %.1f offered, %.1f made; alliances %.1f offered, "
                    + "%.1f made, %.1f followed by a support request; support %.1f asked, %.1f agreed, %.1f given, "
                    + "%.1f refused by an ally; %.1f pacts and alliances broken; %.1f feigned, %.1f of them broken. "
                    + "Wins %s. Supply centres at the end %s. Support that did not come: " + why,
                games, perGame(turns), perGame(pactsOffered), perGame(pactsMade), perGame(alliancesOffered),
                perGame(alliancesMade), perGame(alliancesWithARequest), perGame(supportAsked), perGame(supportAgreed),
                perGame(supportGiven), perGame(refusedByAnAlly), perGame(pactsBroken), perGame(feigned),
                perGame(feignedAndBroken), wins, centres);
        }
    }

    final MapModel board;
    final Map<Power, Mind> minds = new LinkedHashMap<>();
    final Tally tally;
    /** The agreements of the turn being played. */
    final List<Agreement> agreements = new ArrayList<>();
    /** The ids of this turn's agreements that one side made meaning to break. */
    final Set<String> feigned = new HashSet<>();
    /** The ids of this turn's alliances under which support has been asked for. */
    private final Set<String> used = new HashSet<>();
    /** The orders each power gave in the last turn played. */
    final Map<Power, List<Order>> lastOrders = new LinkedHashMap<>();
    /** The commitments each power went into the last order phase with, and what it decided about each. */
    final Map<Power, List<Commitment>> lastCommitments = new LinkedHashMap<>();
    private final OrderValidator validator = new OrderValidator();
    private final UnitAdjuster adjuster = new UnitAdjuster();
    private int turn;

    /** A fresh game on the real map. The profiles are dealt to the powers in order, round and round. */
    Table(long seed, PersonalityProfile[] profiles, Tally tally) {
        this(freshBoard(seed), profiles, tally);
    }

    Table(MapModel board, PersonalityProfile[] profiles, Tally tally) {
        this.board = board;
        this.tally = tally;
        int next = 0;
        for (Power power : board.powers()) {
            minds.put(power, new Mind(power, profiles[next++ % profiles.length]));
        }
    }

    static MapModel freshBoard(long seed) {
        List<PersonalityAssignment> assignments = new ArrayList<>();
        for (String name : Powers.names()) {
            if (!name.equals("Avaria")) {
                assignments.add(new PersonalityAssignment(name, "Diplomat"));
            }
        }
        return new GameSetup(new Random(seed)).createBoard(new GameConfig(6, "Avaria", assignments, 30));
    }

    Mind mind(Power power) {
        return minds.get(power);
    }

    /** Plays whole turns until one power has won or the limit is reached. Returns the winner, or null. */
    Power play(int turns) {
        WinChecker winChecker = new WinChecker(turns);
        Power winner = null;
        while (turn < turns && winner == null) {
            playTurn();
            winner = winChecker.check(turn, board);
        }
        tally.games++;
        tally.turns += turn;
        if (winner != null) {
            tally.wins.merge(minds.get(winner).profile.getName(), 1, Integer::sum);
        }
        for (Mind mind : minds.values()) {
            tally.centres.merge(mind.profile.getName(), board.supplyCount(mind.power), Integer::sum);
        }
        return winner;
    }

    /** One turn: negotiation, orders, adjudication and the report on the agreements. */
    void playTurn() {
        turn++;
        MapSnapshot before = board.snapshot();
        negotiate(before);
        TurnResult result = order(before);
        if (UnitAdjuster.isDue(turn)) {
            adjuster.adjust(turn, board, result);
        }
        MapSnapshot after = board.snapshot();
        for (Mind mind : minds.values()) {
            mind.tracker.onTurnResult(turn, after, result);
            for (Map.Entry<Power, Integer> aggressor : mind.tracker.aggressors().entrySet()) {
                mind.trust.onHostility(aggressor.getKey(), aggressor.getValue());
            }
        }
        report(before);
    }

    int getTurn() {
        return turn;
    }

    // ----- negotiation -----

    /** Every power proposes in turn, round after round, until nobody has anything more to propose. */
    void negotiate(MapSnapshot before) {
        agreements.clear();
        feigned.clear();
        used.clear();
        for (Mind mind : minds.values()) {
            mind.tracker.onPhaseStart(Phase.NEGOTIATION, turn, before);
            mind.asked.clear();
            mind.declined.clear();
        }
        for (int round = 0; round < 8; round++) {
            boolean any = false;
            for (Mind mind : minds.values()) {
                if (before.unitsOf(mind.power).isEmpty()) {
                    continue;
                }
                List<Power> others = new ArrayList<>(minds.keySet());
                others.remove(mind.power);
                List<Proposal> proposals = ProposalInitiator.choose(mind.power, others, mind.beliefs(), mind.trust,
                    mind.assessed(turn), mind.profile, turn, round == 0, mind.asked, mind.declined,
                    Collections.<Proposal>emptySet());
                for (Proposal proposal : proposals) {
                    any = true;
                    propose(mind, proposal);
                }
            }
            if (!any) {
                break;
            }
        }
    }

    /** One proposal and its answer, with everything the agents and the Logger do about it. */
    boolean propose(Mind from, Proposal proposal) {
        Mind to = minds.get(proposal.getTo());
        Kind kind = proposal.getKind();
        from.asked.computeIfAbsent(to.power, k -> EnumSet.noneOf(Kind.class)).add(kind);
        boolean accept = ProposalEvaluator.accepts(proposal, to.power, to.beliefs(), to.trust, to.assessed(turn),
            to.profile, turn);
        if (kind == Kind.SUPPORT) {
            tally.supportAsked++;
            tally.supportAgreed += accept ? 1 : 0;
            Agreement alliance = standing(Kind.ALLIANCE, from.power, to.power);
            if (alliance != null && used.add(alliance.getId())) {
                tally.alliancesWithARequest++;
            }
        } else if (kind == Kind.ALLIANCE) {
            tally.alliancesOffered++;
            tally.alliancesMade += accept ? 1 : 0;
        } else {
            tally.pactsOffered++;
            tally.pactsMade += accept ? 1 : 0;
        }
        if (accept) {
            Commitment theirs = to.trust.addCommitment(from.power, kind, proposal.getSupport(), turn, false);
            Commitment mine = from.trust.addCommitment(to.power, kind, proposal.getSupport(), turn, true);
            Agreement agreement = new Agreement("a" + turn + "-" + agreements.size(), turn, from.power, to.power, kind,
                proposal.getSupport(), Status.PENDING);
            agreements.add(agreement);
            if (theirs.isFeigned() || mine.isFeigned()) {
                feigned.add(agreement.getId());
                tally.feigned++;
            }
        }
        to.trust.notify(from.power, accept);
        from.trust.notify(to.power, accept);
        if (!accept && kind != Kind.SUPPORT) {
            from.declined.add(to.power);
        }
        if (!accept && kind == Kind.SUPPORT) {
            // An ally that refuses support breaks the alliance there and then.
            Agreement alliance = standing(Kind.ALLIANCE, from.power, to.power);
            if (alliance != null) {
                alliance.setStatus(Status.BROKEN);
                alliance.setBrokenBy(to.power);
                alliance.setBrokenIn(Phase.NEGOTIATION);
                from.trust.onBrokenInNegotiation(alliance.copy());
                to.trust.onBrokenInNegotiation(alliance.copy());
                tally.refusedByAnAlly++;
                tally.why.merge("ally refused: " + reason(to, proposal.getSupport()), 1, Integer::sum);
            }
        }
        return accept;
    }

    /** The agreement of a kind between two powers this turn that still stands, or null. */
    Agreement standing(Kind kind, Power one, Power other) {
        for (Agreement agreement : agreements) {
            if (agreement.getKind() == kind && agreement.involves(one) && agreement.involves(other)
                    && agreement.getStatus() == Status.PENDING) {
                return agreement;
            }
        }
        return null;
    }

    // ----- orders -----

    TurnResult order(MapSnapshot before) {
        Adjudicator adjudicator = new Adjudicator();
        lastOrders.clear();
        for (Mind mind : minds.values()) {
            mind.tracker.onPhaseStart(Phase.ORDER, turn, before);
            List<Commitment> commitments = mind.trust.getActiveCommitments(turn);
            lastCommitments.put(mind.power, commitments);
            mind.planner.assess(mind.beliefs(), mind.trust, commitments);
            if (!commitments.isEmpty()) {
                mind.planner.weighPromises(commitments);
                mind.planner.assess(mind.beliefs(), mind.trust, commitments);
            }
            List<Order> orders = mind.planner.generateOrders();
            List<String> problems = validator.validate(mind.power, orders, before);
            if (!problems.isEmpty() || orders.size() != before.unitsOf(mind.power).size()) {
                throw new AssertionError("turn " + turn + " " + mind.power + " gave bad orders " + orders + ": " + problems);
            }
            lastOrders.put(mind.power, orders);
            adjudicator.onOrders(mind.power, orders);
        }
        return adjudicator.adjudicate(board);
    }

    // ----- the Logger's part -----

    /** Judges the turn's agreements by the Logger's rules and tells each power what became of its own. */
    void report(MapSnapshot before) {
        for (Agreement agreement : agreements) {
            if (agreement.getKind() == Kind.SUPPORT) {
                boolean given = false;
                for (Order order : lastOrders.get(agreement.getTo())) {
                    given |= agreement.getSupport().isMetBy(order);
                }
                if (given) {
                    agreement.setStatus(Status.KEPT);
                    tally.supportGiven++;
                } else {
                    breach(agreement, agreement.getTo());
                    Mind promiser = minds.get(agreement.getTo());
                    String reason = "?";
                    for (Commitment commitment : lastCommitments.get(promiser.power)) {
                        if (commitment.getAgreement().getKind() == Kind.SUPPORT
                                && commitment.getPartner().equals(agreement.getFrom())
                                && agreement.getSupport().equals(commitment.getAgreement().getSupport())) {
                            reason = commitment.isFeigned() ? "feigned"
                                : commitment.isHonoured() ? "meant to, but no unit was free"
                                : reason(promiser, agreement.getSupport());
                        }
                    }
                    tally.why.merge("promised, not given: " + reason, 1, Integer::sum);
                }
            }
        }
        for (Agreement agreement : agreements) {
            if (agreement.getKind() == Kind.SUPPORT || agreement.wasBrokenInNegotiation()) {
                continue;
            }
            boolean byOne = attacks(agreement.getFrom(), agreement.getTo(), before);
            boolean byOther = attacks(agreement.getTo(), agreement.getFrom(), before);
            Agreement denied = null;
            for (Agreement other : agreements) {
                if (agreement.getKind() == Kind.ALLIANCE && other.getKind() == Kind.SUPPORT
                        && other.getStatus() == Status.BROKEN && other.involves(agreement.getFrom())
                        && other.involves(agreement.getTo())) {
                    denied = other;
                }
            }
            if (byOne || byOther) {
                breach(agreement, byOne && byOther ? null : byOne ? agreement.getFrom() : agreement.getTo());
                tally.pactsBroken++;
            } else if (denied != null) {
                breach(agreement, denied.getTo());
                tally.pactsBroken++;
            } else {
                agreement.setStatus(Status.KEPT);
            }
        }
        for (Agreement agreement : agreements) {
            if (agreement.getStatus() == Status.BROKEN && feigned.contains(agreement.getId())) {
                tally.feignedAndBroken++;
            }
        }
        for (Mind mind : minds.values()) {
            List<Agreement> kept = new ArrayList<>();
            List<Agreement> broken = new ArrayList<>();
            for (Agreement agreement : agreements) {
                if (agreement.involves(mind.power)) {
                    (agreement.getStatus() == Status.KEPT ? kept : broken).add(agreement.copy());
                }
            }
            mind.trust.onAgreementEvaluated(turn, kept, broken);
            mind.tracker.onRelationshipReport(turn, kept, broken);
        }
    }

    /** Why a power would not give a support, as far as can be told from outside. */
    private String reason(Mind mind, diplomacy.model.SupportRequest request) {
        Unit mover = mind.beliefs().getMap().unitAt(request.getMoverTerritoryId());
        if (mind.planner.cheapestSupporterAlternative(request) < 0) {
            return "it had no unit free";
        }
        if (mover != null && mind.planner.againstAFriend(request, mover.getPower())) {
            return "it would not turn on a partner";
        }
        return "it had something better to do (" + mind.profile.getName() + ")";
    }

    private static void breach(Agreement agreement, Power by) {
        agreement.setStatus(Status.BROKEN);
        agreement.setBrokenBy(by);
        agreement.setBrokenIn(Phase.ORDER);
    }

    /** True if the aggressor moved into the victim's territory, or supported a move into it. */
    private boolean attacks(Power aggressor, Power victim, MapSnapshot before) {
        for (Order order : lastOrders.get(aggressor)) {
            boolean movesIn = order.getType() == OrderType.MOVE
                || (order.getType() == OrderType.SUPPORT && !order.supportsHold());
            if (movesIn) {
                Unit there = before.unitAt(order.getTargetTerritoryId());
                if (victim.equals(before.ownerOf(order.getTargetTerritoryId()))
                        || (there != null && victim.equals(there.getPower()))) {
                    return true;
                }
            }
        }
        return false;
    }
}
