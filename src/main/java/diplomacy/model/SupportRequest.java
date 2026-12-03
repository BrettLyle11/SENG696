package diplomacy.model;

import jade.content.Concept;
import java.util.Objects;

/**
 * The move a support agreement is about: the unit in moverTerritoryId going into
 * targetTerritoryId in that turn (Class 09). The two ids are equal when the support asked for
 * is for the unit holding.
 */
public class SupportRequest implements Concept {
    private String moverTerritoryId;
    private String targetTerritoryId;
    private int turn;

    public SupportRequest() { }

    public SupportRequest(String moverTerritoryId, String targetTerritoryId, int turn) {
        this.moverTerritoryId = moverTerritoryId;
        this.targetTerritoryId = targetTerritoryId;
        this.turn = turn;
    }

    public String getMoverTerritoryId() { return moverTerritoryId; }
    public void setMoverTerritoryId(String moverTerritoryId) { this.moverTerritoryId = moverTerritoryId; }

    public String getTargetTerritoryId() { return targetTerritoryId; }
    public void setTargetTerritoryId(String targetTerritoryId) { this.targetTerritoryId = targetTerritoryId; }

    public int getTurn() { return turn; }
    public void setTurn(int turn) { this.turn = turn; }

    /** True if the support asked for is for the unit holding rather than moving. */
    public boolean isHold() {
        return targetTerritoryId == null || targetTerritoryId.equals(moverTerritoryId);
    }

    /** True if this support order is the support this request asks for. */
    public boolean isMetBy(Order order) {
        if (order.getType() != OrderType.SUPPORT || !moverTerritoryId.equals(order.getSupportedTerritoryId())) {
            return false;
        }
        return isHold() ? order.supportsHold() : targetTerritoryId.equals(order.getTargetTerritoryId());
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof SupportRequest)) {
            return false;
        }
        SupportRequest other = (SupportRequest) o;
        return turn == other.turn && Objects.equals(moverTerritoryId, other.moverTerritoryId)
            && Objects.equals(targetTerritoryId, other.targetTerritoryId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(moverTerritoryId, targetTerritoryId, turn);
    }

    @Override
    public String toString() {
        return isHold() ? moverTerritoryId + " holding" : moverTerritoryId + " -> " + targetTerritoryId;
    }
}
