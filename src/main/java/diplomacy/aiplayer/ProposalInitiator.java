package diplomacy.aiplayer;

import diplomacy.common.Stage;
import diplomacy.model.Kind;
import diplomacy.model.Power;
import diplomacy.model.Powers;
import diplomacy.model.Proposal;
import diplomacy.model.SupportRequest;
import diplomacy.nationpower.MessageExchange;
import jade.core.behaviours.FSMBehaviour;
import jade.core.behaviours.WakerBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;

/**
 * Makes an AI Player's own proposals during the negotiation phase (Class 06; UC 02 step 4;
 * MSC 10). It follows the Initiate Proposals task:
 *
 * <pre>
 * WAIT_FOR_NEGOTIATION -> CHOOSE_PROPOSALS -> SEND_PROPOSAL (one per candidate) -> NEGOTIATING
 *          ^                     ^                                                  |
 *          |                     +---------------- new information -----------------+
 *          +-------------------------------- phase ended ---------------------------+
 * </pre>
 *
 * Each proposal sent gets its own ReplyListener. Whenever something new is learned, such as
 * a reply, an incoming proposal or the Logger's report, the agent chooses again, so an
 * accepted alliance is followed at once by the request for support it was made for. Only the
 * phase ending breaks the loop, and proposals still unanswered then are discarded.
 */
public class ProposalInitiator extends FSMBehaviour {
    private static final int READY = 1;
    private static final int NOTHING = 2;
    private static final int MORE = 3;
    private static final int ALL_SENT = 4;
    private static final int NEW_INFO = 5;
    private static final int PHASE_END = 6;
    /** How long to wait for the Logger's report on the last turn before proposing, so trust is up to date. */
    private static final long REPORT_WAIT = 1200;
    /** At this much trust a power is asked for support even without a pact. */
    private static final double TRUSTED = 0.65;
    /** At this much trust a power is asked to stand against whoever is winning. */
    private static final double COALITION_TRUST = 0.3;
    /** How far apart, in milliseconds, the powers make their opening proposals. */
    private static final long STAGGER = 150;
    /** How long after its opening proposals a power looks again at what it could propose. */
    private static final long SECOND_LOOK = 1500;

    private ProposalState state = ProposalState.WAIT_FOR_NEGOTIATION;
    private final List<Proposal> candidates = new ArrayList<>();
    private final Map<String, Proposal> pending = new LinkedHashMap<>();
    private boolean newInfo;

    private final AIPlayerAgent agent;
    private final Map<String, ReplyListener> listeners = new LinkedHashMap<>();
    /** What has already been proposed to each power this turn. */
    private final Map<Power, Set<Kind>> asked = new HashMap<>();
    /** The powers that turned down a pact this turn; they are not asked again. */
    private final Set<Power> declined = new HashSet<>();
    /** True once this turn's warning about the power that is winning has gone out. */
    private boolean leaderWarningSent;
    /** True once this power has made its opening choice of proposals for the turn. */
    private boolean opened;
    private boolean open;
    private int turn;
    /** The time until which to wait for the Logger's report before proposing. */
    private long proposeAfter;
    /** The earliest time this power proposes in the phase. */
    private long ownMoment;

    private final MessageTemplate lateReplies = MessageTemplate.or(
        MessageTemplate.MatchPerformative(ACLMessage.ACCEPT_PROPOSAL),
        MessageTemplate.MatchPerformative(ACLMessage.REJECT_PROPOSAL));

    private final Stage waiting;
    private final Stage choosing;
    private final Stage sending;
    private final Stage negotiating;

    public ProposalInitiator(AIPlayerAgent a) {
        super(a);
        this.agent = a;

        waiting = new Stage(a) {
            @Override
            protected void enter() {
                state = ProposalState.WAIT_FOR_NEGOTIATION;
                if (open) {
                    finish(READY);
                }
            }

            @Override
            protected void waiting() {
                // A reply that arrives after its negotiation phase is void: nobody is listening for it.
                while (agent.receive(lateReplies) != null) {
                    continue;
                }
            }
        };
        choosing = new Stage(a) {
            @Override
            protected void enter() {
                state = ProposalState.CHOOSE_PROPOSALS;
            }

            @Override
            protected void waiting() {
                if (!open) {
                    finish(PHASE_END);
                    return;
                }
                // Wait for the Logger's report on the last turn, so trust is up to date, but not for
                // ever. Each power also waits its own short moment, so two powers do not offer
                // each other the same pact at the same instant.
                boolean reportIn = agent.getTracker().lastReportTurn() >= turn - 1;
                long wait = (reportIn ? ownMoment : proposeAfter) - System.currentTimeMillis();
                if (wait > 0) {
                    block(wait);
                    return;
                }
                candidates.clear();
                try {
                    candidates.addAll(chooseProposals());
                } catch (RuntimeException e) {
                    // Making no proposal is always allowed; a power that cannot choose simply stays quiet.
                    AIPlayerAgent.LOG.log(Level.WARNING, agent.getLocalName() + " could not choose its proposals", e);
                }
                newInfo = false;
                finish(candidates.isEmpty() ? NOTHING : READY);
            }
        };
        sending = new Stage(a) {
            @Override
            protected void enter() {
                state = ProposalState.SEND_PROPOSAL;
                if (open && !candidates.isEmpty()) {
                    send(candidates.remove(0));
                }
                finish(open && !candidates.isEmpty() ? MORE : ALL_SENT);
            }
        };
        negotiating = new Stage(a) {
            @Override
            protected void enter() {
                state = ProposalState.NEGOTIATING;
                if (!open) {
                    finish(PHASE_END);
                } else if (newInfo) {
                    finish(NEW_INFO);
                }
            }
        };

        registerFirstState(waiting, ProposalState.WAIT_FOR_NEGOTIATION.name());
        registerState(choosing, ProposalState.CHOOSE_PROPOSALS.name());
        registerState(sending, ProposalState.SEND_PROPOSAL.name());
        registerState(negotiating, ProposalState.NEGOTIATING.name());

        registerDefaultTransition(ProposalState.WAIT_FOR_NEGOTIATION.name(), ProposalState.CHOOSE_PROPOSALS.name());
        registerTransition(ProposalState.CHOOSE_PROPOSALS.name(), ProposalState.SEND_PROPOSAL.name(), READY);
        registerTransition(ProposalState.CHOOSE_PROPOSALS.name(), ProposalState.NEGOTIATING.name(), NOTHING);
        registerTransition(ProposalState.CHOOSE_PROPOSALS.name(), ProposalState.WAIT_FOR_NEGOTIATION.name(), PHASE_END);
        registerTransition(ProposalState.SEND_PROPOSAL.name(), ProposalState.SEND_PROPOSAL.name(), MORE);
        registerTransition(ProposalState.SEND_PROPOSAL.name(), ProposalState.NEGOTIATING.name(), ALL_SENT);
        registerTransition(ProposalState.NEGOTIATING.name(), ProposalState.CHOOSE_PROPOSALS.name(), NEW_INFO);
        registerTransition(ProposalState.NEGOTIATING.name(), ProposalState.WAIT_FOR_NEGOTIATION.name(), PHASE_END);
    }

    public ProposalState getState() {
        return state;
    }

    /** The negotiation phase of a turn has begun. */
    public void onPhaseStart(int turn) {
        this.turn = turn;
        open = true;
        newInfo = false;
        asked.clear();
        declined.clear();
        leaderWarningSent = false;
        opened = false;
        pending.clear();
        candidates.clear();
        long now = System.currentTimeMillis();
        ownMoment = now + STAGGER * rank();
        proposeAfter = Math.max(ownMoment, now + (turn > 1 ? REPORT_WAIT : 0));
        waiting.finish(READY);
    }

    /** The negotiation phase is over: proposals still unanswered are discarded. */
    public void onPhaseEnd() {
        open = false;
        for (ReplyListener listener : listeners.values()) {
            agent.removeBehaviour(listener);
        }
        listeners.clear();
        pending.clear();
        candidates.clear();
        choosing.finish(PHASE_END);
        negotiating.finish(PHASE_END);
    }

    /** Something changed that may make another proposal worthwhile. Pending proposals are kept. */
    public void newInfo() {
        if (open) {
            newInfo = true;
            negotiating.finish(NEW_INFO);
        }
    }

    /** A ReplyListener got its answer. */
    void answered(Proposal proposal, boolean accepted) {
        pending.remove(proposal.getId());
        listeners.remove(proposal.getId());
        if (!accepted && proposal.getKind() != Kind.SUPPORT) {
            declined.add(proposal.getTo());
        }
        newInfo();
    }

    /**
     * Decides which powers to approach, from trust, the threats on the board, the personality
     * and the reading of who is winning.
     *
     * <ul>
     * <li>A power whose support would be of use this turn is offered an alliance, and is asked
     *     for that support as soon as it accepts. An ally is asked more readily than anyone.
     * <li>A power that is a danger, or that the others must stand with against whoever is
     *     winning, is offered a non-aggression pact.
     * <li>A partner in a pact, or a power that is well trusted, may be asked for support too,
     *     if there is more to gain. Against the power that is winning, anyone not distrusted
     *     is asked; that power itself is offered nothing.
     * <li>A deceitful personality may have picked a power to trick this turn. That power is
     *     offered a pact that is not meant to be kept, and nothing is asked of it.
     * </ul>
     */
    private List<Proposal> chooseProposals() {
        if (!agent.isPlaying()) {
            return new ArrayList<>();
        }
        Beliefs beliefs = agent.getTracker().getBeliefs();
        if (beliefs.getMap().unitsOf(agent.getPower()).isEmpty()) {
            return new ArrayList<>();
        }
        warnAboutBetrayers();
        OrderPlanner planner = agent.assessedPlanner();
        warnAboutTheLeader(planner.getAssessment());
        boolean opening = !opened;
        opened = true;
        if (opening) {
            // Look again shortly, once the others have made their opening offers.
            final int openedIn = turn;
            agent.addBehaviour(new WakerBehaviour(agent, SECOND_LOOK) {
                @Override
                protected void onWake() {
                    if (open && turn == openedIn) {
                        newInfo();
                    }
                }
            });
        }
        return choose(agent.getPower(), agent.getExchange().getPowers(), beliefs, agent.getTrust(), planner,
            agent.getPersonality(), turn, opening, asked, declined, pending.values());
    }

    /**
     * The proposals a power makes at one moment of a negotiation phase, given what it has
     * already asked this turn and what it is still waiting to hear. It sends nothing and
     * changes nothing, so it can be tried out without any messaging.
     *
     * @param planner a planner that has assessed the current board
     * @param opening true the first time the power chooses in a turn. Then it does not yet
     *     seek an ally to help it hold what it has: the others have not had the chance to offer
     *     peace, which may be all it needs
     * @param asked what has already been proposed to each power this turn
     * @param declined the powers that turned down a pact this turn
     * @param pending the proposals that have not been answered yet
     */
    static List<Proposal> choose(Power self, Collection<Power> others, Beliefs beliefs, TrustManager trust,
                                 OrderPlanner planner, PersonalityProfile personality, int turn, boolean opening,
                                 Map<Power, Set<Kind>> asked, Set<Power> declined, Collection<Proposal> pending) {
        List<Proposal> chosen = new ArrayList<>();
        StrategicAssessment view = planner.getAssessment();
        Power enemy = view.getCommonEnemy();
        Power victim = trust.getVictim(turn);
        Set<Power> waitingOn = new HashSet<>();
        for (Proposal proposal : pending) {
            waitingOn.add(proposal.getTo());
        }
        Map<String, String> reserved = movesAskedFor(self, trust, turn, pending);

        // The powers a pact is being sought with, whatever else is done. Peace with a power is
        // the first answer to the danger from it; an ally against it is sought only if that fails.
        Set<Power> peaceable = new HashSet<>();
        for (Power other : others) {
            Set<Kind> done = asked.getOrDefault(other, EnumSet.noneOf(Kind.class));
            boolean offered = waitingOn.contains(other) && done.contains(Kind.NON_AGGRESSION);
            boolean toBeOffered = !other.equals(victim) && !trust.hasPact(other, turn) && done.isEmpty()
                && !declined.contains(other) && personality.chooseProposal(other, beliefs, trust.getTrust(other),
                    beliefs.getThreats(), view, 0.0) != null;
            // At the opening, anyone not distrusted may yet offer peace of its own accord.
            boolean mayOffer = opening && trust.getTrust(other) >= 0.2 && !view.isCommonEnemy(other);
            if (mayOffer || offered || toBeOffered) {
                peaceable.add(other);
            }
        }

        // What each power's support would be worth this turn. The most useful are seen to first.
        final Map<Power, Double> help = new HashMap<>();
        for (Power other : others) {
            Set<Power> rest = new HashSet<>(peaceable);
            rest.remove(other);
            help.put(other, other.equals(victim) ? 0.0 : planner.helpFrom(other, reserved, rest));
        }
        List<Power> inOrder = new ArrayList<>(others);
        inOrder.sort((a, b) -> Double.compare(help.get(b), help.get(a)));

        // The powers on whose land an attack is being arranged with someone else. It would make
        // no sense to offer them a pact in the same breath, so they are offered nothing.
        Set<Power> marked = new HashSet<>();
        for (Map.Entry<String, String> move : reserved.entrySet()) {
            mark(marked, planner, move.getKey().equals(move.getValue()) ? null : move.getValue());
        }
        for (Power other : others) {
            boolean courted = trust.hasAlliance(other, turn) || (waitingOn.contains(other)
                && asked.getOrDefault(other, EnumSet.noneOf(Kind.class)).contains(Kind.ALLIANCE));
            if (courted) {
                mark(marked, planner, targetOf(planner.supportFromAnAlly(other, reserved)));
            }
        }

        for (Power other : inOrder) {
            if (waitingOn.contains(other)) {
                continue;
            }
            Set<Kind> done = asked.getOrDefault(other, EnumSet.noneOf(Kind.class));
            boolean partner = trust.hasPact(other, turn);
            boolean pactOffered = done.contains(Kind.ALLIANCE) || done.contains(Kind.NON_AGGRESSION);
            boolean free = !partner && !pactOffered && !declined.contains(other);
            if (other.equals(victim)) {
                // The power to be tricked is offered peace, to put it off its guard. Nothing is asked of it.
                if (free) {
                    chosen.add(new Proposal(null, self, other, Kind.NON_AGGRESSION, null));
                }
                continue;
            }
            if (free && !marked.contains(other)) {
                // An alliance that would set this power between two allies, or in which it can see
                // it would have to refuse the other's requests, is not sought.
                double use = planner.conflictsWithAnAlly(other) || !planner.couldServe(other) ? 0.0 : help.get(other);
                Kind kind = personality.chooseProposal(other, beliefs, trust.getTrust(other),
                    beliefs.getThreats(), view, use);
                if (kind == Kind.ALLIANCE) {
                    mark(marked, planner, targetOf(planner.supportFromAnAlly(other, reserved)));
                }
                if (kind != null) {
                    chosen.add(new Proposal(null, self, other, kind, null));
                    continue;
                }
            }
            if (done.contains(Kind.SUPPORT) || other.equals(enemy)) {
                continue;
            }
            SupportRequest request = null;
            if (trust.hasAlliance(other, turn)) {
                // What the alliance is for: an ally owes the support it is asked for.
                request = planner.supportFromAnAlly(other, reserved);
            } else if (partner || trust.getTrust(other) >= TRUSTED) {
                request = planner.suggestSupportRequest(other, reserved);
            }
            if (request == null && enemy != null && trust.getTrust(other) >= COALITION_TRUST) {
                // Against the power that is winning, anyone not distrusted is asked to help, pact or no pact.
                request = planner.suggestSupportRequest(other, enemy, reserved);
            }
            if (request != null) {
                chosen.add(new Proposal(null, self, other, Kind.SUPPORT, request));
                reserve(reserved, request);
            }
        }
        return chosen;
    }

    /**
     * The moves this power has asked support for this turn, agreed or still unanswered, by the
     * territory of the unit that is to make them. A unit can make only one move, so it is not
     * put forward for a second one.
     */
    private static Map<String, String> movesAskedFor(Power self, TrustManager trust, int turn,
                                                     Collection<Proposal> pending) {
        Map<String, String> reserved = new HashMap<>();
        for (Commitment commitment : trust.getActiveCommitments(turn)) {
            SupportRequest request = commitment.getAgreement().getSupport();
            if (request != null && self.equals(commitment.getAgreement().getFrom())) {
                reserve(reserved, request);
            }
        }
        for (Proposal proposal : pending) {
            if (proposal.getSupport() != null) {
                reserve(reserved, proposal.getSupport());
            }
        }
        return reserved;
    }

    /** The territory a support request would send a unit into, or null if it asks for none or for a hold. */
    private static String targetOf(SupportRequest request) {
        return request == null || request.isHold() ? null : request.getTargetTerritoryId();
    }

    /** Adds whoever holds a territory to the powers an attack is being arranged on. */
    private static void mark(Set<Power> marked, OrderPlanner planner, String territory) {
        Power holder = territory == null ? null : planner.holderOf(territory);
        if (holder != null) {
            marked.add(holder);
        }
    }

    private static void reserve(Map<String, String> reserved, SupportRequest request) {
        reserved.put(request.getMoverTerritoryId(),
            request.isHold() ? request.getMoverTerritoryId() : request.getTargetTerritoryId());
    }

    /**
     * Once a turn, tells the other powers that one of them is winning and must be stopped, so
     * they come to see it as this power does. The power in question is not told.
     */
    private void warnAboutTheLeader(StrategicAssessment view) {
        Power enemy = view.getCommonEnemy();
        if (enemy == null || leaderWarningSent) {
            return;
        }
        leaderWarningSent = true;
        MessageExchange exchange = agent.getExchange();
        String claim = "holds " + view.outlook(enemy).getCentres() + " of the " + view.getWinTarget()
            + " supply centres it needs to win and is a threat to us all";
        for (Power other : exchange.getPowers()) {
            if (!other.equals(enemy) && agent.getTrust().getTrust(other) >= COALITION_TRUST) {
                exchange.send(exchange.claim(other, enemy.getName(), claim));
            }
        }
    }

    /** This power's place among the six by name, which spaces out when each one proposes. */
    private int rank() {
        Power self = agent.getPower();
        return self == null ? 0 : Math.max(0, Powers.names().indexOf(self.getName()));
    }

    /** Tells the powers it trusts about any power that broke an agreement with it last turn. */
    private void warnAboutBetrayers() {
        List<Power> betrayers = agent.getTracker().betrayers();
        MessageExchange exchange = agent.getExchange();
        for (Power betrayer : betrayers) {
            for (Power other : exchange.getPowers()) {
                if (!other.equals(betrayer) && agent.getTrust().getTrust(other) >= TrustManager.NEUTRAL) {
                    exchange.send(exchange.claim(other, betrayer.getName(),
                        "broke an agreement with " + agent.getPower().getName()));
                }
            }
        }
        betrayers.clear();
    }

    /** Sends one proposal, if the message exchange lets it through, and starts listening for its reply. */
    private void send(Proposal proposal) {
        MessageExchange exchange = agent.getExchange();
        asked.computeIfAbsent(proposal.getTo(), k -> EnumSet.noneOf(Kind.class)).add(proposal.getKind());
        ACLMessage propose = exchange.propose(proposal.getTo(), proposal.getKind(), proposal.getSupport());
        if (!exchange.validateOutgoing(propose)) {
            return;
        }
        proposal.setId(propose.getConversationId());
        pending.put(proposal.getId(), proposal);
        ReplyListener listener = new ReplyListener(agent, propose, proposal, this);
        listeners.put(proposal.getId(), listener);
        agent.addBehaviour(listener);
    }
}
