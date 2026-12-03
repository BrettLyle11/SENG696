package diplomacy.playerinterface;

import diplomacy.model.MapSnapshot;
import diplomacy.model.Territory;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Works out where to draw each territory. A board arrives as territories and their borders,
 * with no coordinates, so the layout is derived from the borders alone: territories that are
 * few borders apart are drawn close together.
 *
 * <p>It uses multidimensional scaling on the number of borders between every pair of
 * territories, then refines the result by stress majorization. The method has no random
 * step, so the same board is always drawn the same way.
 */
final class BoardLayout {
    private static final int POWER_ITERATIONS = 300;
    private static final int REFINEMENTS = 250;

    private BoardLayout() { }

    /** A position for every territory, as {x, y} with both between 0 and 1. The longer side lies along x. */
    static Map<String, double[]> compute(MapSnapshot map) {
        List<Territory> territories = map.getTerritories();
        int n = territories.size();
        Map<String, Integer> index = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            index.put(territories.get(i).getId(), i);
        }
        double[][] distance = distances(territories, index);
        double[][] position = classicalScaling(distance);
        refine(position, distance);
        normalise(position);

        Map<String, double[]> layout = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            layout.put(territories.get(i).getId(), position[i]);
        }
        return layout;
    }

    /** The number of borders between every pair of territories. */
    private static double[][] distances(List<Territory> territories, Map<String, Integer> index) {
        int n = territories.size();
        double[][] distance = new double[n][n];
        for (int from = 0; from < n; from++) {
            Arrays.fill(distance[from], n);
            distance[from][from] = 0;
            Deque<Integer> queue = new ArrayDeque<>();
            queue.add(from);
            while (!queue.isEmpty()) {
                int at = queue.poll();
                for (String neighbour : territories.get(at).getNeighbours()) {
                    Integer next = index.get(neighbour);
                    if (next != null && next != from && distance[from][next] == n) {
                        distance[from][next] = distance[from][at] + 1;
                        queue.add(next);
                    }
                }
            }
        }
        return distance;
    }

    /** Classical multidimensional scaling: the two leading eigenvectors of the centred squared distances. */
    private static double[][] classicalScaling(double[][] distance) {
        int n = distance.length;
        double[][] b = new double[n][n];
        double[] rowMean = new double[n];
        double mean = 0;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                b[i][j] = distance[i][j] * distance[i][j];
                rowMean[i] += b[i][j] / n;
            }
            mean += rowMean[i] / n;
        }
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                b[i][j] = -0.5 * (b[i][j] - rowMean[i] - rowMean[j] + mean);
            }
        }
        double[][] position = new double[n][2];
        for (int axis = 0; axis < 2; axis++) {
            double[] v = new double[n];
            for (int i = 0; i < n; i++) {
                v[i] = Math.sin(12.9898 * (i + 1) + 78.233 * (axis + 1));
            }
            double eigenvalue = 0;
            for (int iteration = 0; iteration < POWER_ITERATIONS; iteration++) {
                double[] next = new double[n];
                double length = 0;
                for (int i = 0; i < n; i++) {
                    for (int j = 0; j < n; j++) {
                        next[i] += b[i][j] * v[j];
                    }
                    length += next[i] * next[i];
                }
                length = Math.sqrt(length);
                if (length < 1e-12) {
                    break;
                }
                eigenvalue = length;
                for (int i = 0; i < n; i++) {
                    v[i] = next[i] / length;
                }
            }
            double scale = Math.sqrt(Math.max(eigenvalue, 1e-9));
            for (int i = 0; i < n; i++) {
                // A degenerate board falls back to a circle, so nothing is ever drawn on one spot.
                position[i][axis] = eigenvalue > 1e-9 ? scale * v[i]
                    : (axis == 0 ? Math.cos(2 * Math.PI * i / n) : Math.sin(2 * Math.PI * i / n));
            }
            // Remove this axis from the matrix so the next pass finds the second one.
            for (int i = 0; i < n; i++) {
                for (int j = 0; j < n; j++) {
                    b[i][j] -= eigenvalue * v[i] * v[j];
                }
            }
        }
        return position;
    }

    /** Stress majorization: moves each territory to where its distances to the others fit best. */
    private static void refine(double[][] position, double[][] distance) {
        int n = position.length;
        for (int pass = 0; pass < REFINEMENTS; pass++) {
            for (int i = 0; i < n; i++) {
                double x = 0;
                double y = 0;
                double weights = 0;
                for (int j = 0; j < n; j++) {
                    if (i == j) {
                        continue;
                    }
                    double dx = position[i][0] - position[j][0];
                    double dy = position[i][1] - position[j][1];
                    double apart = Math.max(Math.sqrt(dx * dx + dy * dy), 1e-6);
                    double weight = 1.0 / (distance[i][j] * distance[i][j]);
                    x += weight * (position[j][0] + distance[i][j] * dx / apart);
                    y += weight * (position[j][1] + distance[i][j] * dy / apart);
                    weights += weight;
                }
                position[i][0] = x / weights;
                position[i][1] = y / weights;
            }
        }
    }

    /** Scales the positions into the unit square, with the longer side along x. */
    private static void normalise(double[][] position) {
        double[] min = {Double.MAX_VALUE, Double.MAX_VALUE};
        double[] max = {-Double.MAX_VALUE, -Double.MAX_VALUE};
        for (double[] p : position) {
            for (int axis = 0; axis < 2; axis++) {
                min[axis] = Math.min(min[axis], p[axis]);
                max[axis] = Math.max(max[axis], p[axis]);
            }
        }
        boolean swap = max[1] - min[1] > max[0] - min[0];
        for (double[] p : position) {
            double x = (p[0] - min[0]) / Math.max(max[0] - min[0], 1e-9);
            double y = (p[1] - min[1]) / Math.max(max[1] - min[1], 1e-9);
            p[0] = swap ? y : x;
            p[1] = swap ? x : y;
        }
    }
}
