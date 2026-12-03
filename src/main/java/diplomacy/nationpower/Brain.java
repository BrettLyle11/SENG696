package diplomacy.nationpower;

import diplomacy.model.Agreement;
import diplomacy.model.MapSnapshot;
import diplomacy.model.Phase;
import diplomacy.model.Power;
import diplomacy.model.TurnResult;
import jade.lang.acl.ACLMessage;
import java.util.List;

/**
 * What decides for a nation power (Classes 06 and 07). The nationpower components deliver the
 * same events to whichever brain is plugged in: the GuiBrain shows them to the human and the
 * AIBrain reasons about them. That is how the human and the autonomous powers come to play
 * over exactly the same protocols.
 */
public interface Brain {
    /** A phase of a turn has begun, with the board it begins with. */
    void onPhaseStart(Phase phase, int turn, MapSnapshot map);

    /** The phase is over. A power learns this from the next PhaseStart, or from the game ending. */
    void onPhaseEnd(Phase phase, int turn);

    /** The Game Master published how the turn came out and the board that resulted. */
    void onTurnResult(int turn, MapSnapshot map, TurnResult results);

    /** The game has ended, with its winner and the final board. */
    void onGameOver(Power winner, MapSnapshot map);

    /** The Logger reported which of this power's agreements were kept and broken in the turn. */
    void onRelationshipUpdate(int turn, List<Agreement> kept, List<Agreement> broken);

    /**
     * The Logger reported that one of this power's agreements was broken during the negotiation
     * phase: an ally refused support that was asked for, which ends the alliance at once. The
     * agreement says which of the two broke it and how.
     */
    void onAgreementBroken(Agreement agreement);

    /** A proposal or an inform from another power passed the message exchange. */
    void onIncoming(ACLMessage m);
}
