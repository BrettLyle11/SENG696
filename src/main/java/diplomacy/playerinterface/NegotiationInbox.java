package diplomacy.playerinterface;

import diplomacy.nationpower.MessageExchange;
import diplomacy.ontology.Claims;
import diplomacy.ontology.FormAgreement;
import jade.lang.acl.ACLMessage;
import java.util.ArrayList;
import java.util.List;

/**
 * The human's negotiation inbox (Class 07; UC 03 steps 4 to 6): the proposals and informs
 * other powers have sent this turn. The human answers a proposal from here, and the reply is
 * built on the stored message.
 */
public class NegotiationInbox {
    private final List<InboxEntry> entries = new ArrayList<>();
    private final MessageExchange exchange;

    public NegotiationInbox(MessageExchange exchange) {
        this.exchange = exchange;
    }

    public List<InboxEntry> getEntries() {
        return entries;
    }

    /** Files a message that has passed the message exchange and returns its entry. */
    public InboxEntry add(ACLMessage m) {
        InboxEntry entry;
        if (m.getPerformative() == ACLMessage.PROPOSE) {
            FormAgreement offer = exchange.agreementIn(m);
            entry = new InboxEntry(m.getConversationId(), m, exchange.powerOf(m.getSender()), offer.getKind(),
                offer.getSupport(), null, null, exchange.getTurn());
        } else {
            Claims claims = exchange.claimsIn(m);
            entry = new InboxEntry(m.getConversationId(), m, exchange.powerOf(m.getSender()), null, null,
                claims.getSubject(), claims.getClaim(), exchange.getTurn());
        }
        entries.add(entry);
        return entry;
    }

    /**
     * Builds the human's answer to a proposal: an ACCEPT_PROPOSAL or REJECT_PROPOSAL made on
     * the stored message. Returns null if there is no open proposal with that id.
     */
    public ACLMessage reply(String id, boolean accept) {
        InboxEntry entry = find(id);
        if (entry == null || !entry.isOpen()) {
            return null;
        }
        entry.markAnswered();
        return exchange.reply(entry.getMessage(), accept);
    }

    /** The entry with this id, or null. */
    public InboxEntry find(String id) {
        for (InboxEntry entry : entries) {
            if (entry.getId().equals(id)) {
                return entry;
            }
        }
        return null;
    }

    /**
     * Closes the inbox at the end of a negotiation phase. Proposals still unanswered are
     * discarded: no reply is sent and nothing is logged. Returns them.
     */
    public List<InboxEntry> expire() {
        List<InboxEntry> expired = new ArrayList<>();
        for (InboxEntry entry : entries) {
            if (entry.isOpen()) {
                entry.markExpired();
                expired.add(entry);
            }
        }
        return expired;
    }

    public void clear() {
        entries.clear();
    }
}
