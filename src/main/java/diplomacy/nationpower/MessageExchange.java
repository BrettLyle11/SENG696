package diplomacy.nationpower;

import diplomacy.common.AgentDirectory;
import diplomacy.common.Messages;
import diplomacy.model.Kind;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.SupportRequest;
import diplomacy.model.Territory;
import diplomacy.model.Unit;
import diplomacy.ontology.AgreementReached;
import diplomacy.ontology.Claims;
import diplomacy.ontology.FormAgreement;
import diplomacy.ontology.SupportRefused;
import jade.core.AID;
import jade.core.Agent;
import jade.lang.acl.ACLMessage;
import jade.util.leap.Iterator;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * The one way a power talks to other powers (Classes 06 and 07). Every outgoing message
 * passes validateOutgoing() and every incoming one passes deliverIncoming(), so the human and
 * the AI Players are held to the same rules:
 *
 * <ul>
 * <li>the message is in the fixed set: a proposal of an alliance, a non-aggression pact or a
 *     support, an accept, a reject, or an inform;
 * <li>the phase is negotiation; a message out of phase is void;
 * <li>the other party is another power in the game.
 * </ul>
 *
 * It also reports to the Logger what became of this power's own proposals: an accepted one
 * as an agreement, and a support request that an ally refused as a breach of the alliance.
 * Each is reported once, by the proposer, and only while the negotiation phase lasts.
 */
public class MessageExchange {
    private final Set<Kind> fixedSet = EnumSet.allOf(Kind.class);
    private Phase phase;
    private final Set<Power> powers = new LinkedHashSet<>();
    /** The powers this one is allied with for the turn being negotiated. */
    private final Set<Power> allies = new LinkedHashSet<>();

    private final Agent agent;
    private Power self;
    private final Map<Power, AID> directory = new LinkedHashMap<>();
    private AID logger;
    private int turn;
    private MapSnapshot board;
    private String lastError;

    public MessageExchange(Agent agent) {
        this.agent = agent;
    }

    /** Sets the power this exchange speaks for. */
    public void setSelf(Power self) {
        this.self = self;
    }

    /** Follows the game: the brain passes on every phase start, and null when a phase ends. */
    public void setPhase(Phase phase, int turn, MapSnapshot board) {
        this.phase = phase;
        this.turn = turn;
        if (board != null) {
            this.board = board;
        }
        if (phase == Phase.NEGOTIATION) {
            // An alliance is for the turn it was made in, so each negotiation phase starts without any.
            allies.clear();
        }
        if (phase == Phase.NEGOTIATION && (directory.isEmpty() || turn <= 1)) {
            refresh();
        }
    }

    /** Forgets the game that has ended. */
    public void reset() {
        phase = null;
        turn = 0;
        board = null;
        powers.clear();
        allies.clear();
        directory.clear();
        logger = null;
    }

    /** Looks the other powers and the Logger up in the Directory Facilitator. */
    public void refresh() {
        directory.clear();
        powers.clear();
        for (Map.Entry<Power, AID> entry : AgentDirectory.findPowers(agent).entrySet()) {
            if (!entry.getKey().equals(self)) {
                directory.put(entry.getKey(), entry.getValue());
                powers.add(entry.getKey());
            }
        }
        logger = AgentDirectory.find(agent, AgentDirectory.LOGGER);
    }

    /** The other powers in the game. */
    public Set<Power> getPowers() {
        return Collections.unmodifiableSet(powers);
    }

    public Phase getPhase() { return phase; }

    public int getTurn() { return turn; }

    /** Why the last validateOutgoing() or send() failed, or null. */
    public String lastError() { return lastError; }

    /** The power an agent plays, or null if it is not a power in this game. */
    public Power powerOf(AID aid) {
        for (Map.Entry<Power, AID> entry : directory.entrySet()) {
            if (entry.getValue().equals(aid)) {
                return entry.getKey();
            }
        }
        return null;
    }

    // ----- building the messages of the fixed set -----

    /**
     * PROPOSE FormAgreement(kind, support) to another power. Returns null if that power has no
     * agent in this game, which validateOutgoing() then reports.
     */
    public ACLMessage propose(Power to, Kind kind, SupportRequest support) {
        AID receiver = directory.get(to);
        return receiver == null ? null : Messages.propose(agent, receiver, new FormAgreement(kind, support),
            Messages.conversationId(Messages.PROPOSE, agent));
    }

    /** INFORM Claims(subject, claim) to another power: one-way, no reply. Null if the power has no agent. */
    public ACLMessage claim(Power to, String subject, String claim) {
        AID receiver = directory.get(to);
        return receiver == null ? null : Messages.inform(agent, receiver,
            new Claims(subject == null ? "" : subject, claim == null ? "" : claim),
            Messages.conversationId(Messages.CLAIM, agent));
    }

    /** The ACCEPT_PROPOSAL or REJECT_PROPOSAL for a proposal, returning its FormAgreement unchanged. */
    public ACLMessage reply(ACLMessage proposal, boolean accept) {
        ACLMessage reply = proposal.createReply();
        reply.setPerformative(accept ? ACLMessage.ACCEPT_PROPOSAL : ACLMessage.REJECT_PROPOSAL);
        reply.setContent(proposal.getContent());
        return reply;
    }

    /** The FormAgreement a proposal or a reply carries, or null. */
    public FormAgreement agreementIn(ACLMessage m) {
        return Messages.content(agent, m, FormAgreement.class);
    }

    /** The Claims an inform carries, or null. */
    public Claims claimsIn(ACLMessage m) {
        return Messages.content(agent, m, Claims.class);
    }

    // ----- the checks -----

    /**
     * Checks a message before it is sent. If it returns false the message must not be sent,
     * and lastError() says why.
     */
    public boolean validateOutgoing(ACLMessage m) {
        lastError = null;
        if (phase != Phase.NEGOTIATION) {
            return refuse("the negotiation phase is not open");
        }
        Power to = m == null ? null : receiver(m);
        if (to == null) {
            return refuse("the receiver is not another power in the game");
        }
        int act = m.getPerformative();
        if (act == ACLMessage.INFORM) {
            Claims claims = claimsIn(m);
            if (claims == null || isBlank(claims.getSubject()) || isBlank(claims.getClaim())) {
                return refuse("an inform needs a subject and a claim");
            }
            return true;
        }
        if (act != ACLMessage.PROPOSE && act != ACLMessage.ACCEPT_PROPOSAL && act != ACLMessage.REJECT_PROPOSAL) {
            return refuse("the message is not in the fixed set");
        }
        FormAgreement agreement = agreementIn(m);
        if (agreement == null || agreement.getKind() == null || !fixedSet.contains(agreement.getKind())) {
            return refuse("the message is not in the fixed set");
        }
        if (act == ACLMessage.PROPOSE) {
            String problem = termsProblem(self, to, agreement);
            if (problem != null) {
                return refuse(problem);
            }
        }
        return true;
    }

    /**
     * Checks a message from another power. If it returns false the message is void and is
     * discarded: no reply is sent and nothing is logged.
     */
    public boolean deliverIncoming(ACLMessage m) {
        if (phase != Phase.NEGOTIATION) {
            return false;
        }
        Power from = powerOf(m.getSender());
        if (from == null) {
            refresh();
            from = powerOf(m.getSender());
        }
        if (from == null) {
            return false;
        }
        if (m.getPerformative() == ACLMessage.INFORM) {
            Claims claims = claimsIn(m);
            return claims != null && !isBlank(claims.getSubject()) && !isBlank(claims.getClaim());
        }
        if (m.getPerformative() == ACLMessage.PROPOSE) {
            FormAgreement agreement = agreementIn(m);
            return agreement != null && agreement.getKind() != null && fixedSet.contains(agreement.getKind())
                && termsProblem(from, self, agreement) == null;
        }
        return false;
    }

    /** Sends a message if it passes validateOutgoing(). Returns false, with lastError() set, if it does not. */
    public boolean send(ACLMessage m) {
        if (!validateOutgoing(m)) {
            return false;
        }
        if (m.getPerformative() == ACLMessage.ACCEPT_PROPOSAL && agreementIn(m).getKind() == Kind.ALLIANCE) {
            // Accepting an alliance makes the proposer an ally for the turn.
            allies.add(receiver(m));
        }
        agent.send(m);
        return true;
    }

    /**
     * Tells the Logger that the other power accepted this power's proposal. Called by the
     * proposer only, so each agreement is logged once, and only in the negotiation phase.
     */
    public void logAgreement(int turn, Power to, Kind kind, SupportRequest support) {
        if (phase != Phase.NEGOTIATION || logger == null) {
            return;
        }
        if (kind == Kind.ALLIANCE) {
            allies.add(to);
        }
        agent.send(Messages.inform(agent, logger, new AgreementReached(turn, self, to, kind, support),
            Messages.conversationId(Messages.AGREEMENT, agent)));
    }

    /** The powers this one has an alliance with for the turn being negotiated, as far as it still stands. */
    public Set<Power> getAllies() {
        return Collections.unmodifiableSet(allies);
    }

    /** True if this power has an alliance with the other for the turn being negotiated, and it still stands. */
    public boolean isAlly(Power other) {
        return other != null && allies.contains(other);
    }

    /**
     * Another power refused the support this power asked it for. If the two are allies, that
     * breaks the alliance: an ally owes the support it is asked for. The Logger is told, so it
     * can record the breach and let both sides know. Called by the proposer only, and only in
     * the negotiation phase. Returns true if there was an alliance to break.
     */
    public boolean reportRefusal(Power refuser, SupportRequest support) {
        if (phase != Phase.NEGOTIATION || logger == null || support == null || !allies.remove(refuser)) {
            return false;
        }
        agent.send(Messages.inform(agent, logger, new SupportRefused(turn, self, refuser, support),
            Messages.conversationId(Messages.REFUSAL, agent)));
        return true;
    }

    /** The Logger reported that the alliance with a power is broken, so it no longer counts as an ally. */
    public void allianceEnded(Power partner) {
        allies.remove(partner);
    }

    /**
     * Why the terms of a proposal are not valid on the current board, or null if they are. Only
     * a support request has terms: the proposer must have a unit where the move starts, the
     * move must be one that unit can make, and the power asked must have a unit that borders
     * the territory the support goes into.
     */
    private String termsProblem(Power proposer, Power asked, FormAgreement agreement) {
        SupportRequest support = agreement.getSupport();
        if (agreement.getKind() != Kind.SUPPORT) {
            return support == null ? null : "only a support request names a move";
        }
        if (support == null || board == null) {
            return "a support request must name the move to support";
        }
        if (support.getTurn() != turn) {
            return "a support request must be for the current turn";
        }
        String mover = support.getMoverTerritoryId();
        Unit unit = board.unitAt(mover);
        if (unit == null || !unit.getPower().equals(proposer)) {
            return proposer.getName() + " has no unit in " + name(mover);
        }
        String target = support.getTargetTerritoryId();
        if (!support.isHold()) {
            if (!board.adjacent(mover, target)) {
                return name(target) + " does not border " + name(mover);
            }
            Unit defender = board.unitAt(target);
            if (asked.equals(board.ownerOf(target)) || (defender != null && asked.equals(defender.getPower()))) {
                return asked.getName() + " cannot be asked to support a move into its own territory";
            }
        }
        for (Unit helper : board.unitsOf(asked)) {
            String at = helper.getTerritoryId();
            boolean able = support.isHold() ? board.adjacent(at, mover)
                : OrderValidator.canSupportMove(board, at, mover, target);
            if (able) {
                return null;
            }
        }
        // Support goes into a territory the supporting unit borders.
        return asked.getName() + " has no unit bordering " + name(support.isHold() ? mover : target)
            + ", so it cannot give that support";
    }

    private Power receiver(ACLMessage m) {
        Iterator receivers = m.getAllReceiver();
        if (!receivers.hasNext()) {
            return null;
        }
        Power to = powerOf((AID) receivers.next());
        return receivers.hasNext() || to == null || to.equals(self) ? null : to;
    }

    private boolean refuse(String reason) {
        lastError = reason;
        return false;
    }

    private String name(String territoryId) {
        Territory territory = board == null ? null : board.territory(territoryId);
        return territory == null ? String.valueOf(territoryId) : territory.getName();
    }

    private static boolean isBlank(String text) {
        return text == null || text.trim().isEmpty();
    }
}
