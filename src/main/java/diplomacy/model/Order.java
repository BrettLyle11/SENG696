package diplomacy.model;

import jade.content.Concept;
import java.util.Objects;

/**
 * What one unit is told to do in a turn (Class 09). A move gives a target, and a support also
 * gives the unit it supports: supportedTerritoryId is where that unit stands, and
 * targetTerritoryId is where it is moving to. A support with no target, or with the target
 * equal to the supported territory, supports that unit holding.
 */
public class Order implements Concept {
    private String unitTerritoryId;
    private OrderType type;
    private String targetTerritoryId;
    private String supportedTerritoryId;

    public Order() { }

    public Order(String unitTerritoryId, OrderType type, String targetTerritoryId, String supportedTerritoryId) {
        this.unitTerritoryId = unitTerritoryId;
        this.type = type;
        this.targetTerritoryId = targetTerritoryId;
        this.supportedTerritoryId = supportedTerritoryId;
    }

    public static Order hold(String unitTerritoryId) {
        return new Order(unitTerritoryId, OrderType.HOLD, null, null);
    }

    public static Order move(String unitTerritoryId, String targetTerritoryId) {
        return new Order(unitTerritoryId, OrderType.MOVE, targetTerritoryId, null);
    }

    /** A support for the unit in supportedTerritoryId moving into targetTerritoryId. */
    public static Order supportMove(String unitTerritoryId, String supportedTerritoryId, String targetTerritoryId) {
        return new Order(unitTerritoryId, OrderType.SUPPORT, targetTerritoryId, supportedTerritoryId);
    }

    /** A support for the unit in supportedTerritoryId holding its territory. */
    public static Order supportHold(String unitTerritoryId, String supportedTerritoryId) {
        return new Order(unitTerritoryId, OrderType.SUPPORT, null, supportedTerritoryId);
    }

    public String getUnitTerritoryId() { return unitTerritoryId; }
    public void setUnitTerritoryId(String unitTerritoryId) { this.unitTerritoryId = unitTerritoryId; }

    public OrderType getType() { return type; }
    public void setType(OrderType type) { this.type = type; }

    public String getTargetTerritoryId() { return targetTerritoryId; }
    public void setTargetTerritoryId(String targetTerritoryId) { this.targetTerritoryId = targetTerritoryId; }

    public String getSupportedTerritoryId() { return supportedTerritoryId; }
    public void setSupportedTerritoryId(String supportedTerritoryId) { this.supportedTerritoryId = supportedTerritoryId; }

    /** True for a support order that backs a unit holding rather than moving. */
    public boolean supportsHold() {
        return type == OrderType.SUPPORT
            && (targetTerritoryId == null || targetTerritoryId.equals(supportedTerritoryId));
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Order)) {
            return false;
        }
        Order other = (Order) o;
        return Objects.equals(unitTerritoryId, other.unitTerritoryId) && type == other.type
            && Objects.equals(targetTerritoryId, other.targetTerritoryId)
            && Objects.equals(supportedTerritoryId, other.supportedTerritoryId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(unitTerritoryId, type, targetTerritoryId, supportedTerritoryId);
    }

    @Override
    public String toString() {
        if (type == OrderType.MOVE) {
            return unitTerritoryId + " -> " + targetTerritoryId;
        }
        if (type == OrderType.SUPPORT) {
            return supportsHold()
                ? unitTerritoryId + " supports " + supportedTerritoryId + " holding"
                : unitTerritoryId + " supports " + supportedTerritoryId + " -> " + targetTerritoryId;
        }
        return unitTerritoryId + " holds";
    }
}
