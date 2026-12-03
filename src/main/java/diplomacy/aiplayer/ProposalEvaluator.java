package diplomacy.aiplayer;

import diplomacy.common.Messages;
import diplomacy.model.Kind;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Power;
import diplomacy.model.Proposal;
import diplomacy.model.SupportRequest;
import diplomacy.model.Unit;
import diplomacy.nationpower.MessageExchange;
import diplomacy.ontology.Claims;
import diplomacy.ontology.FormAgreement;
import jade.core.behaviours.CyclicBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import java.util.Collections;
import java.util.HashMap;
import java.util.logging.Level;

/**
 * Handles what other powers send during negotiation (Class 06; UC 02 steps 5, 6 and 8;
 * MSC 10). An incoming proposal is scored on gain, risk and trust against the personality's
 * accept threshold, then accepted or rejected. A request for support from an ally is granted
 * unless refusing is worth the alliance, because refusing breaks it. An incoming inform is
 * recorded as intel, weighted by how far the sender is trusted. Anything that arrives outside
 * the negotiation phase is discarded by the message exchange and never gets this far.
 *
 * <p>A deceitful personality that has picked the sender as the power to trick this turn says
 * yes to whatever it offers, and means none of it.
 */
public class ProposalEvaluator extends CyclicBehaviour {
    private final MessageTemplate template = MessageTemplate.or(
        Messages.template(ACLMessage.PROPOSE, Messages.PROPOSE),
        Messages.template(ACLMessage.INFORM, Messages.CLAIM));
    private final ProposalInitiator initiator;
    private final AIPlayerAgent agent;

    public ProposalEvaluator(AIPlayerAgent agent, ProposalInitiator initiator) {
        super(agent);
        this.agent = agent;
        this.initiator = initiator;
    }

    @Override
    public void action() {
        ACLMessage m = myAgent.receive(template);
        if (m == null) {
            block();
            return;
        }
        if (!agent.isPlaying() || !agent.getExchange().deliverIncoming(m)) {
            return;
        }
        try {
            if (m.getPerformative() == ACLMessage.PROPOSE) {
                evaluate(m);
            } else {
                recordIntel(m);
            }
            initiator.newInfo();
        } catch (RuntimeException e) {
            // One message that cannot be handled must not take the whole power out of the game.
            AIPlayerAgent.LOG.log(Level.WARNING, agent.getLocalName() + " could not handle a message from "
                + m.getSender().getLocalName(), e);
        }
    }

    /** Scores the offer and answers it; an accepted offer becomes a commitment to the sender. */
    private void evaluate(ACLMessage propose) {
        MessageExchange exchange = agent.getExchange();
        FormAgreement offer = exchange.agreementIn(propose);
        Power from = exchange.powerOf(propose.getSender());
        Proposal proposal = new Proposal(propose.getConversationId(), from, agent.getPower(), offer.getKind(),
            offer.getSupport());

        boolean accept = accepts(proposal, agent.getPower(), agent.getTracker().getBeliefs(), agent.getTrust(),
            agent.assessedPlanner(), agent.getPersonality(), exchange.getTurn());
        if (!exchange.send(exchange.reply(propose, accept))) {
            return;
        }
        if (accept) {
            agent.getTrust().addCommitment(from, offer.getKind(), offer.getSupport(), exchange.getTurn(), false);
        }
        // Where it rejected, the refusal is noted against the sender's trust.
        agent.getTrust().notify(from, accept);
    }

    /**
     * True if the offer is a request for support from an ally that this AI Player will not
     * refuse. Saying no to an ally breaks the alliance, so the request is weighed as a promise
     * is: it is refused only if what the supporting unit could do instead is worth more than
     * breaking the alliance costs this personality. A request that would turn the unit against
     * another ally is not owed, but one against a partner in a mere non-aggression pact
     * usually is, because the alliance weighs more.
     */
    static boolean owedToAnAlly(Proposal p, Power self, Beliefs beliefs, TrustManager trust, OrderPlanner planner,
                                PersonalityProfile personality, int turn) {
        return p.getKind() == Kind.SUPPORT && p.getSupport() != null && trust.alliance(p.getFrom(), turn) != null
            && planner.wouldGive(p.getSupport(), p.getFrom());
    }

    /**
     * Decides whether a power accepts an offer: it does if the offer scores at least its
     * personality's accept threshold, or if it is support an ally is owed, or if it means to
     * trick the sender. The planner must have assessed the board the offer is about.
     */
    static boolean accepts(Proposal p, Power self, Beliefs beliefs, TrustManager trust, OrderPlanner planner,
                           PersonalityProfile personality, int turn) {
        if (feigns(p, trust, turn)) {
            return true;
        }
        if (p.getKind() == Kind.SUPPORT && (p.getSupport() == null || !planner.wouldGive(p.getSupport(), p.getFrom()))) {
            // Support it would not give in the end is not promised, unless the promise is a trick.
            return false;
        }
        if (p.getKind() == Kind.ALLIANCE && (!planner.couldServe(p.getFrom()) || planner.conflictsWithAnAlly(p.getFrom()))) {
            // An alliance it can see it would have to break by refusing support is not entered.
            return false;
        }
        if (p.getKind() != Kind.SUPPORT && planner.arrangingAttackOn(p.getFrom())) {
            // It is arranging an attack on the sender with an ally, so it does not promise it peace.
            return false;
        }
        return score(p, self, beliefs, trust, planner, personality, turn) >= personality.getAcceptThreshold()
            || owedToAnAlly(p, self, beliefs, trust, planner, personality, turn);
    }

    /**
     * True if the offer comes from the power this one has picked to trick this turn. It is
     * accepted whatever it is, to keep that power off its guard, and recorded as feigned.
     */
    static boolean feigns(Proposal p, TrustManager trust, int turn) {
        return p.getFrom().equals(trust.getVictim(turn));
    }

    /** Records what another power claimed, and lets it colour the trust in whoever the claim is about. */
    private void recordIntel(ACLMessage inform) {
        MessageExchange exchange = agent.getExchange();
        Claims claims = exchange.claimsIn(inform);
        Power sender = exchange.powerOf(inform.getSender());
        double weight = agent.getTrust().getTrust(sender);
        Intel intel = new Intel(sender, claims.getSubject(), claims.getClaim(), weight);
        agent.getTracker().getBeliefs().getIntel().add(intel);

        for (Power about : exchange.getPowers()) {
            if (!about.equals(sender) && intel.getSubject().toLowerCase().contains(about.getName().toLowerCase())) {
                if (intel.isWarning()) {
                    agent.getTrust().onHearsay(about, -0.1 * weight);
                } else if (intel.isPraise()) {
                    agent.getTrust().onHearsay(about, 0.05 * weight);
                }
            }
        }
    }

    /**
     * How good an offer looks to a power: its personality weighs the gain against the risk and
     * the trust. The reading of the game counts for much of it. Peace is worth more with a
     * power whose units are near or coming closer; when one power is winning, the others'
     * offers are worth more and the leader's own are worth less; and helping an attack on the
     * leader is worth more than helping any other.
     */
    static double score(Proposal p, Power self, Beliefs beliefs, TrustManager trust, OrderPlanner planner,
                        PersonalityProfile personality, int turn) {
        Power from = p.getFrom();
        MapSnapshot map = beliefs.getMap();
        StrategicAssessment view = planner.getAssessment();
        Power enemy = view.getCommonEnemy();
        double gain;
        double risk;

        if (p.getKind() == Kind.SUPPORT) {
            SupportRequest request = p.getSupport();
            double alternative = planner.cheapestSupporterAlternative(request);
            if (alternative < 0) {
                return -1.0;
            }
            Power victim = null;
            if (!request.isHold()) {
                Unit defender = map.unitAt(request.getTargetTerritoryId());
                victim = defender != null ? defender.getPower() : map.ownerOf(request.getTargetTerritoryId());
            }
            if (self.equals(victim)) {
                return -1.0;
            }
            // An ally is owed support; a pact partner gets some goodwill; hurting a distrusted power is a bonus.
            gain = 0.3 + (trust.hasAlliance(from, turn) ? 0.4 : trust.hasPact(from, turn) ? 0.15 : 0.0)
                + (victim == null ? 0.1 : 0.25 * (1.0 - trust.getTrust(victim)));
            // The cost is what the supporting unit would otherwise do, and any pact it would break.
            risk = alternative / 10.0 + (victim != null && trust.hasPact(victim, turn) ? 0.8 : 0.0);
            // Helping to bring down the power that is winning is worth more; helping that power is not wanted.
            if (victim != null && victim.equals(enemy)) {
                gain += 0.2 + 0.4 * view.dominance(enemy);
            }
            if (from.equals(enemy)) {
                risk += 0.3 + 0.5 * view.dominance(enemy);
            }
        } else {
            boolean stronger = map.supplyCount(from) > map.supplyCount(self);
            // The more of its units stand near this power's land or are coming closer, the more peace with it is worth.
            gain = 0.25 + 0.75 * view.menace(from) + (stronger ? 0.2 : 0.0);
            // Peace with a power costs the chance to take its supply centres, and it may not hold.
            risk = 0.5 * personality.getAggression() * planner.prizeOffered(from)
                + 0.3 * (1.0 - trust.getTrust(from));
            if (p.getKind() == Kind.ALLIANCE) {
                // An ally whose support this power could use itself is worth more.
                gain += (beliefs.sharesAnEnemyWith(from) ? 0.15 : 0.0)
                    + (planner.helpFrom(from, new HashMap<String, String>(), Collections.<Power>emptySet()) > 0.0
                        ? 0.2 : 0.0);
                risk += 0.1;
            }
            if (from.equals(enemy)) {
                // Peace with the power that is winning only lets it win.
                risk += 0.3 + 0.6 * view.dominance(enemy);
            } else if (enemy != null) {
                // The others have to stand together.
                gain += 0.2 + 0.3 * view.dominance(enemy);
            }
        }
        return personality.weigh(clamp(gain), clamp(risk), trust.getTrust(from));
    }

    private static double clamp(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }
}
