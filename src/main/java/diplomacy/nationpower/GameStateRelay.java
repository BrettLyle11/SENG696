package diplomacy.nationpower;

import diplomacy.common.Messages;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Phase;
import diplomacy.ontology.Ack;
import diplomacy.ontology.AgreementBroken;
import diplomacy.ontology.GameOver;
import diplomacy.ontology.PhaseStart;
import diplomacy.ontology.RelationshipUpdate;
import diplomacy.ontology.TurnPublished;
import jade.core.Agent;
import jade.core.behaviours.CyclicBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Receives the broadcasts of the Game Master and the Logger, acknowledges each one, and
 * relays it to the brain (Classes 06 and 07). It keeps the power's copy of the board, which
 * changes only through these broadcasts.
 *
 * <p>There is no phase-end message. A power ends its current phase when the next PhaseStart
 * arrives, so the relay derives onPhaseEnd() from it. A broadcast that is resent because its
 * acknowledgement was lost is acknowledged again but relayed only once.
 */
public class GameStateRelay extends CyclicBehaviour {
    private static final int REMEMBERED = 64;

    private final Brain brain;
    private Phase phase;
    private int turn;
    private MapSnapshot map;

    private final MessageTemplate template = Messages.template(ACLMessage.INFORM,
        Messages.PHASE, Messages.RESULT, Messages.GAME_OVER, Messages.REPORT);
    private final Deque<String> relayed = new ArrayDeque<>();

    public GameStateRelay(Agent a, Brain brain) {
        super(a);
        this.brain = brain;
    }

    public Phase getPhase() { return phase; }

    public int getTurn() { return turn; }

    public MapSnapshot getMap() { return map; }

    @Override
    public void action() {
        ACLMessage broadcast = myAgent.receive(template);
        if (broadcast == null) {
            block();
            return;
        }
        Object content = Messages.content(myAgent, broadcast);
        if (content == null) {
            // Unreadable, so not acknowledged: the sender will send it again.
            return;
        }
        myAgent.send(Messages.reply(myAgent, broadcast, ACLMessage.INFORM, new Ack(broadcast.getConversationId())));
        if (relayed.contains(broadcast.getConversationId())) {
            return;
        }
        relayed.addLast(broadcast.getConversationId());
        if (relayed.size() > REMEMBERED) {
            relayed.removeFirst();
        }

        if (content instanceof PhaseStart) {
            onPhaseStart((PhaseStart) content);
        } else if (content instanceof TurnPublished) {
            TurnPublished published = (TurnPublished) content;
            map = published.getBoard();
            brain.onTurnResult(published.getTurn(), published.getBoard(), published.getResults());
        } else if (content instanceof RelationshipUpdate) {
            RelationshipUpdate update = (RelationshipUpdate) content;
            brain.onRelationshipUpdate(update.getTurn(), update.getKept(), update.getBroken());
        } else if (content instanceof AgreementBroken) {
            brain.onAgreementBroken(((AgreementBroken) content).getAgreement());
        } else if (content instanceof GameOver) {
            GameOver over = (GameOver) content;
            endPhase();
            turn = 0;
            map = over.getBoard();
            brain.onGameOver(over.getWinner(), over.getBoard());
        }
    }

    private void onPhaseStart(PhaseStart start) {
        boolean stale = phase != null && (start.getTurn() < turn
            || (start.getTurn() == turn && start.getPhase().ordinal() <= phase.ordinal()));
        if (stale) {
            return;
        }
        endPhase();
        phase = start.getPhase();
        turn = start.getTurn();
        map = start.getBoard();
        brain.onPhaseStart(phase, turn, map);
    }

    private void endPhase() {
        if (phase != null) {
            Phase ended = phase;
            phase = null;
            brain.onPhaseEnd(ended, turn);
        }
    }
}
