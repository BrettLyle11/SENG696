package diplomacy.gamemaster;

import diplomacy.common.Messages;
import diplomacy.model.Order;
import diplomacy.model.Power;
import diplomacy.nationpower.OrderValidator;
import diplomacy.ontology.IllegalOrders;
import diplomacy.ontology.OrderReceived;
import diplomacy.ontology.SubmitOrders;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import jade.proto.AchieveREResponder;
import java.util.ArrayList;
import java.util.List;

/**
 * Takes one order list from every power in the order phase (MSC 11; UC 01 step 9). The Game
 * Master re-validates every list against its own board and is the authority on which orders
 * are legal; a sender's own check is only advisory. A legal list is stored with the
 * Adjudicator and confirmed with OrderReceived. A list with an illegal order is refused with
 * IllegalOrders naming those orders, and that power does not count as submitted.
 */
public class OrderCollector extends AchieveREResponder {
    private final MessageTemplate template;
    private final GameMasterAgent gm;
    private final OrderValidator validator = new OrderValidator();
    /** The legal list waiting to be stored, or null when the request repeats one already taken. */
    private List<Order> accepted;

    public OrderCollector(GameMasterAgent gm) {
        this(gm, Messages.requestTemplate(Messages.ORDERS));
    }

    private OrderCollector(GameMasterAgent gm, MessageTemplate template) {
        super(gm, template);
        this.gm = gm;
        this.template = template;
    }

    public MessageTemplate getTemplate() {
        return template;
    }

    @Override
    protected ACLMessage handleRequest(ACLMessage request) {
        accepted = null;
        SubmitOrders submit = Messages.content(gm, request, SubmitOrders.class);
        Power power = gm.powerOf(request.getSender());
        if (submit == null || power == null) {
            return refuse(request, submit == null ? new ArrayList<>() : submit.getOrders());
        }
        TurnController controller = gm.getController();
        if (submit.getTurn() == gm.getTurn() && controller.hasSubmitted(power)) {
            // A resend of a list already taken: confirm it again and change nothing.
            return null;
        }
        if (controller.getState() != TurnState.ORDER || submit.getTurn() != gm.getTurn()) {
            // Orders sent out of phase are void.
            return refuse(request, submit.getOrders());
        }
        List<Order> illegal = validator.illegal(power, submit.getOrders(), gm.getMap().snapshot());
        if (!illegal.isEmpty()) {
            GameMasterAgent.LOG.info(power + " submitted illegal orders: " + illegal);
            return refuse(request, illegal);
        }
        accepted = submit.getOrders();
        return null;
    }

    @Override
    protected ACLMessage prepareResultNotification(ACLMessage request, ACLMessage response) {
        Power power = gm.powerOf(request.getSender());
        ACLMessage received = Messages.reply(gm, request, ACLMessage.INFORM, new OrderReceived(gm.getTurn(), power));
        if (accepted != null) {
            TurnController controller = gm.getController();
            controller.getAdjudicator().onOrders(power, accepted);
            accepted = null;
            controller.onOrdersReceived(power);
        }
        return received;
    }

    private ACLMessage refuse(ACLMessage request, List<Order> illegal) {
        return Messages.reply(gm, request, ACLMessage.REFUSE, new IllegalOrders(gm.getTurn(), illegal));
    }
}
