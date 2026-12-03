package diplomacy.common;

import diplomacy.ontology.DiplomacyOntology;
import jade.content.AgentAction;
import jade.content.ContentElement;
import jade.content.Predicate;
import jade.content.lang.Codec;
import jade.content.lang.sl.SLCodec;
import jade.content.onto.OntologyException;
import jade.content.onto.basic.Action;
import jade.core.AID;
import jade.core.Agent;
import jade.domain.FIPANames;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Builds and reads the ACL messages of Section 6: FIPA ACL with the FIPA SL content language,
 * the DiplomacyOntology, and a conversation id that ties replies to requests.
 *
 * <p>A conversation id has the form kind-number-sender, for example start-0-player. The kind
 * names the conversation, which lets each behaviour's MessageTemplate pick out exactly the
 * messages meant for it.
 */
public final class Messages {
    public static final String START = "start";
    public static final String ASSIGN = "assign";
    public static final String ADVANCE = "advance";
    public static final String ORDERS = "orders";
    public static final String LOG = "log";
    public static final String LOG_GAME_OVER = "logover";
    public static final String PROPOSE = "propose";
    public static final String AGREEMENT = "agreement";
    public static final String REFUSAL = "refusal";
    public static final String CLAIM = "claim";
    public static final String RECAP = "recap";
    public static final String PHASE = "phase";
    public static final String RESULT = "result";
    public static final String GAME_OVER = "gameover";
    public static final String REPORT = "report";

    private static final String LANGUAGE = new SLCodec().getName();
    private static final AtomicLong SEQUENCE = new AtomicLong();
    private static final Logger TRACE = Logger.getLogger(Messages.class.getName());

    private Messages() { }

    /** Registers the SL codec and the ontology with an agent's content manager. Called from setup(). */
    public static void prepare(Agent a) {
        a.getContentManager().registerLanguage(new SLCodec());
        a.getContentManager().registerOntology(DiplomacyOntology.getInstance());
    }

    /** A fresh conversation id of the given kind. */
    public static String conversationId(String kind, Agent sender) {
        return kind + "-" + SEQUENCE.getAndIncrement() + "-" + sender.getLocalName();
    }

    /** The kind a message's conversation id starts with, or an empty string. */
    public static String kindOf(ACLMessage m) {
        String id = m.getConversationId();
        if (id == null) {
            return "";
        }
        int dash = id.indexOf('-');
        return dash < 0 ? id : id.substring(0, dash);
    }

    /** A REQUEST of the FIPA Request protocol asking the receiver to perform the action. */
    public static ACLMessage request(Agent a, AID to, AgentAction action, String conversationId) {
        ACLMessage m = create(ACLMessage.REQUEST, to, conversationId);
        m.setProtocol(FIPANames.InteractionProtocol.FIPA_REQUEST);
        fill(a, m, new Action(to, action));
        return m;
    }

    /** A PROPOSE of the FIPA Propose protocol asking the receiver to enter into the action. */
    public static ACLMessage propose(Agent a, AID to, AgentAction action, String conversationId) {
        ACLMessage m = create(ACLMessage.PROPOSE, to, conversationId);
        m.setProtocol(FIPANames.InteractionProtocol.FIPA_PROPOSE);
        fill(a, m, new Action(to, action));
        return m;
    }

    /** An INFORM carrying a predicate. to may be null when the caller adds the receivers itself. */
    public static ACLMessage inform(Agent a, AID to, Predicate predicate, String conversationId) {
        ACLMessage m = create(ACLMessage.INFORM, to, conversationId);
        fill(a, m, predicate);
        return m;
    }

    /** A reply to a message, with the given communicative act and a predicate as its content. */
    public static ACLMessage reply(Agent a, ACLMessage to, int performative, Predicate predicate) {
        ACLMessage reply = to.createReply();
        reply.setPerformative(performative);
        reply.setLanguage(LANGUAGE);
        reply.setOntology(DiplomacyOntology.NAME);
        fill(a, reply, predicate);
        return reply;
    }

    /**
     * The content of a message as an ontology object: the predicate itself, or the agent action
     * inside an action expression. Returns null if the content cannot be read, which callers
     * treat as a message outside the protocol.
     */
    public static Object content(Agent a, ACLMessage m) {
        if (m.getContent() == null) {
            return null;
        }
        try {
            ContentElement element = a.getContentManager().extractContent(m);
            return element instanceof Action ? ((Action) element).getAction() : element;
        } catch (Codec.CodecException | OntologyException | RuntimeException e) {
            TRACE.log(Level.FINE, a.getLocalName() + " could not read a message from "
                + (m.getSender() == null ? "?" : m.getSender().getLocalName()), e);
            return null;
        }
    }

    /** The content of a message if it is of the given type, otherwise null. */
    public static <T> T content(Agent a, ACLMessage m, Class<T> type) {
        Object content = content(a, m);
        return type.isInstance(content) ? type.cast(content) : null;
    }

    /** Matches messages with this communicative act whose conversation is one of the given kinds. */
    public static MessageTemplate template(int performative, String... kinds) {
        final Set<String> wanted = new HashSet<>(Arrays.asList(kinds));
        MessageTemplate kind = new MessageTemplate(new MessageTemplate.MatchExpression() {
            @Override
            public boolean match(ACLMessage m) {
                return wanted.contains(kindOf(m));
            }
        });
        return MessageTemplate.and(MessageTemplate.MatchPerformative(performative),
            MessageTemplate.and(MessageTemplate.MatchOntology(DiplomacyOntology.NAME), kind));
    }

    /** The same, limited to the FIPA Request protocol. Used by the AchieveREResponders. */
    public static MessageTemplate requestTemplate(String... kinds) {
        return MessageTemplate.and(MessageTemplate.MatchProtocol(FIPANames.InteractionProtocol.FIPA_REQUEST),
            template(ACLMessage.REQUEST, kinds));
    }

    private static ACLMessage create(int performative, AID to, String conversationId) {
        ACLMessage m = new ACLMessage(performative);
        if (to != null) {
            m.addReceiver(to);
        }
        m.setLanguage(LANGUAGE);
        m.setOntology(DiplomacyOntology.NAME);
        m.setConversationId(conversationId);
        return m;
    }

    private static void fill(Agent a, ACLMessage m, ContentElement content) {
        try {
            a.getContentManager().fillContent(m, content);
        } catch (Codec.CodecException | OntologyException e) {
            // Only a term missing from the ontology or a bean with an empty mandatory slot gets here.
            throw new IllegalStateException(a.getLocalName() + " could not encode "
                + content.getClass().getSimpleName() + ": " + e.getMessage(), e);
        }
    }
}
