package diplomacy.playerinterface;

import diplomacy.model.Agreement;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Order;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.Powers;
import diplomacy.model.TurnResult;
import diplomacy.nationpower.Brain;
import diplomacy.nationpower.SubmitOrdersInitiator;
import jade.lang.acl.ACLMessage;
import java.util.ArrayList;
import java.util.List;

/**
 * The brain of the human power (Class 07). Where the AIBrain reasons about each event, this
 * one shows it: the nationpower components deliver the same events to both, which is what
 * keeps the human on the same rules and protocols as the autonomous powers.
 */
public class GuiBrain implements Brain, SubmitOrdersInitiator.Listener {
    private final GameWindow window;
    private final GameStateView view;
    private final NegotiationInbox inbox;
    private final PlayerInterfaceAgent agent;

    public GuiBrain(PlayerInterfaceAgent agent, GameWindow window, GameStateView view, NegotiationInbox inbox) {
        this.agent = agent;
        this.window = window;
        this.view = view;
        this.inbox = inbox;
    }

    @Override
    public void onPhaseStart(Phase phase, int turn, MapSnapshot map) {
        if (agent.getPower() == null) {
            return;
        }
        if (!view.isStarted()) {
            // The phase announcement overtook the Game Master's confirmation of the start.
            agent.gameStarted(Powers.forGame(agent.getPower().getName()), map);
        }
        view.onPhaseStart(phase, turn, map);
        agent.getExchange().setPhase(phase, turn, map);
        if (phase == Phase.NEGOTIATION) {
            // Agreements last one turn, so the list of them starts empty.
            agent.getRelations().newTurn();
            inbox.clear();
        }
        window.render(map);
        window.showPhase(phase, turn);
        agent.showAllies();
        if (phase == Phase.ORDER && map.unitsOf(agent.getPower()).isEmpty()) {
            // No units, so the order list is empty; the Game Master still needs it to end the phase.
            agent.submitOrders(new ArrayList<>());
        }
    }

    @Override
    public void onPhaseEnd(Phase phase, int turn) {
        view.onPhaseEnd();
        agent.getExchange().setPhase(null, turn, null);
        if (phase == Phase.NEGOTIATION) {
            // Whatever is still unanswered, on either side, is discarded with the phase.
            agent.dropWaitingProposals();
            inbox.expire();
            window.negotiationClosed();
        }
    }

    @Override
    public void onTurnResult(int turn, MapSnapshot map, TurnResult results) {
        view.onTurnResult(turn, map, results);
        window.render(map);
        window.showResults(results);
    }

    @Override
    public void onGameOver(Power winner, MapSnapshot map) {
        view.onGameOver(winner, map);
        window.render(map);
        window.showGameOver(winner);
        agent.leaveGame();
    }

    @Override
    public void onRelationshipUpdate(int turn, List<Agreement> kept, List<Agreement> broken) {
        agent.getRelations().reported(kept, broken);
        window.showReport(turn, kept, broken, agent.getRelations().records());
        agent.showAllies();
    }

    /**
     * An alliance of the human's ended during negotiation because one ally refused the other
     * support. The inbox says so at once; the turn's report lists it again with the rest.
     */
    @Override
    public void onAgreementBroken(Agreement agreement) {
        Power self = agent.getPower();
        if (self == null || !agreement.involves(self)) {
            return;
        }
        agent.getExchange().allianceEnded(agreement.partnerOf(self));
        agent.getRelations().broken(agreement);
        window.showBroken(agreement);
        agent.showAllies();
    }

    @Override
    public void onIncoming(ACLMessage m) {
        window.showEntry(inbox.add(m));
        agent.showAllies();
    }

    /** The Game Master confirmed that the negotiation phase of the turn is ending. */
    void advanced(int turn) {
        if (view.getPhase() == Phase.NEGOTIATION && view.getTurn() == turn) {
            window.negotiationsEnded();
        }
    }

    // ----- SubmitOrdersInitiator.Listener -----

    @Override
    public void ordersAccepted(int turn) {
        window.ordersAccepted();
    }

    /** The Game Master refused the list (UC 03 exception 10a): show the illegal orders for the human to correct. */
    @Override
    public void ordersRefused(int turn, List<Order> illegal) {
        List<String> problems = new ArrayList<>();
        for (Order order : illegal) {
            problems.add(Describe.order(view.getBoard(), order) + " is not a legal order");
        }
        if (problems.isEmpty()) {
            problems.add("The Game Master did not accept the order list");
        }
        window.markIllegal(problems);
    }

    @Override
    public boolean stillOrdering(int turn) {
        return agent.getRelay().getPhase() == Phase.ORDER && agent.getRelay().getTurn() == turn;
    }
}
