package diplomacy.ontology;

import diplomacy.model.MapSnapshot;
import diplomacy.model.Power;
import jade.content.AgentAction;

/** The Game Master asks the Logger to record the end of the game. Answered with GameOverLogged. */
public class LogGameOver implements AgentAction {
    private Power winner;
    private MapSnapshot board;

    public LogGameOver() { }

    public LogGameOver(Power winner, MapSnapshot board) {
        this.winner = winner;
        this.board = board;
    }

    public Power getWinner() { return winner; }
    public void setWinner(Power winner) { this.winner = winner; }

    public MapSnapshot getBoard() { return board; }
    public void setBoard(MapSnapshot board) { this.board = board; }
}
