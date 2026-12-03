package diplomacy.ontology;

import jade.content.Predicate;

/** The Game Master tells the Player Interface why it cannot start the game. Sent with FAILURE. */
public class ConfigError implements Predicate {
    private String reason;

    public ConfigError() { }

    public ConfigError(String reason) { this.reason = reason; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
}
