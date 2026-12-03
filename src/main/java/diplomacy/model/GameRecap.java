package diplomacy.model;

import jade.content.Concept;
import java.util.ArrayList;
import java.util.List;

/**
 * The summary of a finished game: its winner, the board after every turn, every agreement and
 * every report (Class 09).
 */
public class GameRecap implements Concept {
    private Power winner;
    private List<MapSnapshot> mapPerTurn = new ArrayList<>();
    private List<Agreement> agreements = new ArrayList<>();
    private List<RelationshipReport> reports = new ArrayList<>();

    public GameRecap() { }

    public Power getWinner() { return winner; }
    public void setWinner(Power winner) { this.winner = winner; }

    public List<MapSnapshot> getMapPerTurn() { return mapPerTurn; }
    public void setMapPerTurn(List<MapSnapshot> mapPerTurn) {
        this.mapPerTurn = mapPerTurn == null ? new ArrayList<>() : mapPerTurn;
    }

    public List<Agreement> getAgreements() { return agreements; }
    public void setAgreements(List<Agreement> agreements) {
        this.agreements = agreements == null ? new ArrayList<>() : agreements;
    }

    public List<RelationshipReport> getReports() { return reports; }
    public void setReports(List<RelationshipReport> reports) {
        this.reports = reports == null ? new ArrayList<>() : reports;
    }
}
