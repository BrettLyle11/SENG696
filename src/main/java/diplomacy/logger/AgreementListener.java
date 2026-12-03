package diplomacy.logger;

import diplomacy.common.Messages;
import diplomacy.model.Agreement;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Power;
import diplomacy.model.SupportRequest;
import diplomacy.model.Territory;
import diplomacy.ontology.AgreementReached;
import diplomacy.ontology.SupportRefused;
import jade.core.behaviours.CyclicBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

/**
 * Picks up the one-way informs with which a proposer reports what became of its proposal
 * (MSC 10; UC 04 step 2).
 *
 * <ul>
 * <li>AgreementReached: the proposal was accepted. One record is appended with status PENDING.
 * <li>SupportRefused: an ally refused the support it was asked for. An alliance obliges each
 *     ally to give that support, so the alliance is marked BROKEN straight away and both
 *     parties are told.
 * </ul>
 *
 * Each is sent by the proposer and once. A refusal between powers that are not allied is never
 * sent, and would be ignored here.
 */
public class AgreementListener extends CyclicBehaviour {
    private final MessageTemplate template = Messages.template(ACLMessage.INFORM, Messages.AGREEMENT,
        Messages.REFUSAL);
    private final LoggerAgent logger;

    public AgreementListener(LoggerAgent logger) {
        super(logger);
        this.logger = logger;
    }

    @Override
    public void action() {
        ACLMessage inform = myAgent.receive(template);
        if (inform == null) {
            block();
            return;
        }
        Object content = Messages.content(myAgent, inform);
        GameLogStore store = logger.getStore();
        if (content == null || !store.isOpen() || store.readAll().isFinished()) {
            return;
        }
        if (logger.powerOf(inform.getSender()) == null) {
            logger.refreshPowers();
        }
        Power sender = logger.powerOf(inform.getSender());
        int currentTurn = store.readAll().getTurns().size() + 1;
        if (content instanceof AgreementReached) {
            record((AgreementReached) content, sender, currentTurn, inform);
        } else if (content instanceof SupportRefused) {
            record((SupportRefused) content, sender, currentTurn, inform);
        }
    }

    private void record(AgreementReached reached, Power sender, int currentTurn, ACLMessage inform) {
        // The agreement must come from its proposer and be for the turn now being played.
        boolean fromProposer = reached.getFrom() != null && reached.getFrom().equals(sender);
        if (!fromProposer || reached.getTurn() != currentTurn || reached.getTo() == null || reached.getKind() == null) {
            LoggerAgent.LOG.fine("Ignored an agreement report from " + inform.getSender().getLocalName());
            return;
        }
        Agreement agreement = logger.getAgreements().append(reached.getTurn(), reached.getFrom(), reached.getTo(),
            reached.getKind(), reached.getSupport());
        LoggerAgent.LOG.info("Agreement " + agreement.getId() + " logged: " + agreement);
    }

    private void record(SupportRefused refused, Power sender, int currentTurn, ACLMessage inform) {
        // The report must come from the power that asked, and be about the turn now being played.
        boolean fromAsker = refused.getFrom() != null && refused.getFrom().equals(sender);
        if (!fromAsker || refused.getTurn() != currentTurn || refused.getTo() == null || refused.getSupport() == null) {
            LoggerAgent.LOG.fine("Ignored a refusal report from " + inform.getSender().getLocalName());
            return;
        }
        String note = refused.getTo().getName() + " refused to support " + describe(refused.getFrom(),
            refused.getSupport(), logger.getStore().readAll().boardBefore(currentTurn));
        Agreement alliance = logger.getAgreements().breakAlliance(refused.getTurn(), refused.getFrom(),
            refused.getTo(), note);
        if (alliance == null) {
            // The two are not allied this turn, so nothing was owed.
            LoggerAgent.LOG.fine("No alliance to break between " + refused.getFrom() + " and " + refused.getTo());
            return;
        }
        LoggerAgent.LOG.info("Agreement " + alliance.getId() + " broken during negotiation: " + note);
        logger.sendBroken(alliance);
    }

    /** For example "Avaria's unit in Palewater moving into Ravensreach". */
    private static String describe(Power asker, SupportRequest support, MapSnapshot board) {
        String unit = asker.getName() + "'s unit in " + name(board, support.getMoverTerritoryId());
        return support.isHold() ? unit + " holding" : unit + " moving into " + name(board, support.getTargetTerritoryId());
    }

    private static String name(MapSnapshot board, String territoryId) {
        Territory territory = board == null ? null : board.territory(territoryId);
        return territory == null ? String.valueOf(territoryId) : territory.getName();
    }
}
