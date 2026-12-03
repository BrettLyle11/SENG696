package diplomacy.playerinterface;

import diplomacy.model.Kind;
import diplomacy.model.Power;
import diplomacy.model.SupportRequest;
import jade.lang.acl.ACLMessage;

/**
 * One message in the human's negotiation inbox (Class 07): a proposal waiting for an answer,
 * or an inform. The original message is kept so the answer can be made with createReply() on
 * it.
 */
public class InboxEntry {
    private final String id;
    private final ACLMessage message;
    private final Power from;
    /** The kind of agreement proposed, or null for an inform. */
    private final Kind kind;
    private final SupportRequest support;

    /** For an inform: what the sender claims, and about what. */
    private final String subject;
    private final String claim;
    private final int turn;
    private boolean answered;
    private boolean expired;

    InboxEntry(String id, ACLMessage message, Power from, Kind kind, SupportRequest support, String subject,
               String claim, int turn) {
        this.id = id;
        this.message = message;
        this.from = from;
        this.kind = kind;
        this.support = support;
        this.subject = subject;
        this.claim = claim;
        this.turn = turn;
    }

    public String getId() { return id; }

    public ACLMessage getMessage() { return message; }

    public Power getFrom() { return from; }

    public Kind getKind() { return kind; }

    public SupportRequest getSupport() { return support; }

    public String getSubject() { return subject; }

    public String getClaim() { return claim; }

    public int getTurn() { return turn; }

    /** True for a proposal, which wants an answer; false for an inform, which does not. */
    public boolean isProposal() { return kind != null; }

    /** True while a proposal can still be answered. */
    public boolean isOpen() { return isProposal() && !answered && !expired; }

    void markAnswered() { answered = true; }

    void markExpired() { expired = true; }
}
