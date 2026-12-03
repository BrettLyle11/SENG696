package diplomacy.model;

import jade.content.Concept;
import java.util.ArrayList;
import java.util.List;

/** One of the 45 spaces on the board, with the ids of the territories it borders (Class 09). */
public class Territory implements Concept {
    private String id;
    private String name;
    private boolean isSupplyCentre;
    private List<String> neighbours = new ArrayList<>();

    public Territory() { }

    public Territory(String id, String name, boolean isSupplyCentre, List<String> neighbours) {
        this.id = id;
        this.name = name;
        this.isSupplyCentre = isSupplyCentre;
        setNeighbours(neighbours);
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public boolean getIsSupplyCentre() { return isSupplyCentre; }
    public void setIsSupplyCentre(boolean isSupplyCentre) { this.isSupplyCentre = isSupplyCentre; }

    public List<String> getNeighbours() { return neighbours; }
    public void setNeighbours(List<String> neighbours) {
        this.neighbours = neighbours == null ? new ArrayList<>() : new ArrayList<>(neighbours);
    }

    /** True if this territory borders the territory with the given id. */
    public boolean borders(String territoryId) {
        return neighbours.contains(territoryId);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Territory && id != null && id.equals(((Territory) o).id);
    }

    @Override
    public int hashCode() {
        return id == null ? 0 : id.hashCode();
    }

    @Override
    public String toString() {
        return name + " (" + id + ")";
    }
}
