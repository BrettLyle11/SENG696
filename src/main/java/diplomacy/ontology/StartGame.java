package diplomacy.ontology;

import diplomacy.model.GameConfig;
import jade.content.AgentAction;

/** The Player Interface asks the Game Master to start a game. Answered with GameStarted or ConfigError. */
public class StartGame implements AgentAction {
    private GameConfig cfg;

    public StartGame() { }

    public StartGame(GameConfig cfg) { this.cfg = cfg; }

    public GameConfig getCfg() { return cfg; }
    public void setCfg(GameConfig cfg) { this.cfg = cfg; }
}
