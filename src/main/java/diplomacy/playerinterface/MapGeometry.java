package diplomacy.playerinterface;

import diplomacy.model.MapSnapshot;
import diplomacy.model.Territory;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Turns the positions of the territories into a map: a region for every territory, the
 * borders between them, and a coastline.
 *
 * <p>Each territory gets the ground that is nearer to it than to any other territory, or to
 * the sea that is scattered around the land. The straight edges this gives are then roughened
 * so the borders look drawn rather than ruled. Two regions that touch on the drawing do not
 * always border each other in the game, because the board has closed borders; such a border is
 * marked impassable and is drawn as a ridge. In the rare case that two bordering territories
 * do not touch on the drawing, they are listed as a crossing and joined by a line instead.
 */
final class MapGeometry {
    private static final double LAND_ROUGHNESS = 0.26;
    private static final double COAST_ROUGHNESS = 0.38;
    /** A common border shorter than this, in pixels, is too small to read as a border. */
    private static final double SHORTEST_BORDER = 9.0;
    /** How many times the map is redrawn to bring bordering territories into contact. */
    private static final int REPAIRS = 12;
    /** No two territories are drawn closer together than this share of the typical distance between neighbours. */
    private static final double CLOSEST = 0.8;
    private static final int SPREAD_PASSES = 40;

    /** One territory as drawn. */
    static final class Region {
        final String id;
        final Path2D.Double outline = new Path2D.Double();
        /** Where the territory's unit, marker and name go. */
        double x;
        double y;

        Region(String id) {
            this.id = id;
        }
    }

    /** A stretch of border between two territories, or of coast if b is null. */
    static final class Border {
        final String a;
        final String b;
        final boolean passable;
        final Path2D.Double line = new Path2D.Double();

        Border(String a, String b, boolean passable) {
            this.a = a;
            this.b = b;
            this.passable = passable;
        }
    }

    final Map<String, Region> regions = new LinkedHashMap<>();
    final List<Border> borders = new ArrayList<>();
    /** Pairs of bordering territories whose regions do not touch on the drawing. */
    final List<String[]> crossings = new ArrayList<>();
    /** The typical distance between neighbouring territories, in pixels. */
    final double spacing;

    private MapGeometry(double spacing) {
        this.spacing = spacing;
    }

    /** The territory whose region contains a point, or null if the point is at sea. */
    String regionAt(double x, double y) {
        for (Region region : regions.values()) {
            if (region.outline.contains(x, y)) {
                return region.id;
            }
        }
        return null;
    }

    /**
     * Builds the map inside a rectangle.
     *
     * <p>If two bordering territories come out not touching, their positions are moved a little
     * closer and the map is drawn again, a few times over. The drawing with the fewest such
     * pairs is kept; usually that is none.
     *
     * @param layout a position for every territory, as {x, y} between 0 and 1
     */
    static MapGeometry build(MapSnapshot map, Map<String, double[]> layout, double left, double top, double width,
                             double height) {
        Map<String, double[]> positions = new HashMap<>();
        for (Map.Entry<String, double[]> entry : layout.entrySet()) {
            positions.put(entry.getKey(), entry.getValue().clone());
        }
        MapGeometry best = null;
        for (int attempt = 0; attempt < REPAIRS; attempt++) {
            MapGeometry drawn = draw(map, positions, left, top, width, height);
            if (best == null || drawn.crossings.size() < best.crossings.size()) {
                best = drawn;
            }
            if (drawn.crossings.isEmpty()) {
                break;
            }
            for (String[] apart : drawn.crossings) {
                double[] a = positions.get(apart[0]);
                double[] b = positions.get(apart[1]);
                for (int axis = 0; axis < 2; axis++) {
                    double step = (b[axis] - a[axis]) * 0.12;
                    a[axis] += step;
                    b[axis] -= step;
                }
            }
        }
        return best;
    }

    private static MapGeometry draw(MapSnapshot map, Map<String, double[]> layout, double left, double top,
                                    double width, double height) {
        List<Territory> territories = map.getTerritories();
        int land = territories.size();
        // The land is kept clear of the edges, so there is sea all the way round it. How far
        // clear depends on how big the regions come out, so the land is placed twice.
        double insetX = width * 0.075;
        double insetY = height * 0.10;
        List<double[]> sites = place(territories, layout, left, top, width, height, insetX, insetY);
        double inset = typicalSpacing(sites) * 0.78 + 6;
        insetX = Math.max(insetX, inset);
        insetY = Math.max(insetY, inset);
        sites = place(territories, layout, left, top, width, height, insetX, insetY);
        spread(sites, typicalSpacing(sites) * CLOSEST, left + insetX, top + insetY, left + width - insetX,
            top + height - insetY);
        double spacing = typicalSpacing(sites);
        MapGeometry geometry = new MapGeometry(spacing);
        List<int[]> neighbours = new ArrayList<>();
        for (int i = 0; i < land; i++) {
            for (int j = i + 1; j < land; j++) {
                if (map.adjacent(territories.get(i).getId(), territories.get(j).getId())) {
                    neighbours.add(new int[] {i, j});
                }
            }
        }
        addSea(sites, land, neighbours, spacing, left, top, width, height);

        double far = 4 * spacing;
        double[][] frame = {{left - far, top - far}, {left + width + far, top - far},
            {left + width + far, top + height + far}, {left - far, top + height + far}};

        // The roughened line of each border between two territories, kept so both sides share it.
        Map<String, List<double[]>> shared = new HashMap<>();
        Map<String, Double> sharedLength = new HashMap<>();
        for (int i = 0; i < land; i++) {
            List<double[]> corners = new ArrayList<>(Arrays.asList(frame));
            List<Integer> beyond = new ArrayList<>(Arrays.asList(-1, -1, -1, -1));
            for (int j = 0; j < sites.size() && corners.size() >= 3; j++) {
                if (j != i) {
                    cut(corners, beyond, sites.get(i), sites.get(j), j);
                }
            }
            String id = territories.get(i).getId();
            Region region = new Region(id);
            placeCentre(region, corners);
            int coast = 0;
            boolean started = false;
            for (int k = 0; k < corners.size(); k++) {
                double[] from = corners.get(k);
                double[] to = corners.get((k + 1) % corners.size());
                int other = beyond.get(k);
                List<double[]> line;
                if (other >= 0 && other < land) {
                    String otherId = territories.get(other).getId();
                    String key = id.compareTo(otherId) < 0 ? id + "|" + otherId : otherId + "|" + id;
                    List<double[]> known = shared.get(key);
                    if (known == null) {
                        line = roughen(from, to, key.hashCode(), LAND_ROUGHNESS);
                        shared.put(key, line);
                        sharedLength.put(key, distance(from, to));
                        Border border = new Border(id, otherId, map.adjacent(id, otherId));
                        trace(border.line, line, true);
                        geometry.borders.add(border);
                    } else {
                        line = new ArrayList<>(known);
                        Collections.reverse(line);
                    }
                } else {
                    line = roughen(from, to, (id + "~" + coast++).hashCode(), COAST_ROUGHNESS);
                    Border border = new Border(id, null, false);
                    trace(border.line, line, true);
                    geometry.borders.add(border);
                }
                trace(region.outline, line, !started);
                started = true;
            }
            region.outline.closePath();
            geometry.regions.put(id, region);
        }

        for (Territory t : territories) {
            for (String neighbour : t.getNeighbours()) {
                if (t.getId().compareTo(neighbour) < 0) {
                    Double length = sharedLength.get(t.getId() + "|" + neighbour);
                    if (length == null || length < SHORTEST_BORDER) {
                        geometry.crossings.add(new String[] {t.getId(), neighbour});
                    }
                }
            }
        }
        return geometry;
    }

    /** Puts every territory at its place inside the rectangle, leaving a margin of sea around the land. */
    private static List<double[]> place(List<Territory> territories, Map<String, double[]> layout, double left,
                                        double top, double width, double height, double insetX, double insetY) {
        List<double[]> sites = new ArrayList<>();
        for (Territory t : territories) {
            double[] p = layout.get(t.getId());
            sites.add(new double[] {left + insetX + p[0] * (width - 2 * insetX),
                top + insetY + p[1] * (height - 2 * insetY)});
        }
        return sites;
    }

    /**
     * Pushes apart territories that were placed too close together, so that none comes out as a
     * sliver too small to hold its unit and its name. They stay inside the rectangle given.
     */
    private static void spread(List<double[]> sites, double closest, double minX, double minY, double maxX,
                               double maxY) {
        for (int pass = 0; pass < SPREAD_PASSES; pass++) {
            boolean moved = false;
            for (int i = 0; i < sites.size(); i++) {
                for (int j = i + 1; j < sites.size(); j++) {
                    double[] a = sites.get(i);
                    double[] b = sites.get(j);
                    double apart = distance(a, b);
                    if (apart >= closest) {
                        continue;
                    }
                    // Two territories on the very same spot are parted along a fixed direction.
                    double ux = apart < 1e-6 ? 1 : (b[0] - a[0]) / apart;
                    double uy = apart < 1e-6 ? 0 : (b[1] - a[1]) / apart;
                    double push = (closest - apart) / 2;
                    a[0] = clamp(a[0] - ux * push, minX, maxX);
                    a[1] = clamp(a[1] - uy * push, minY, maxY);
                    b[0] = clamp(b[0] + ux * push, minX, maxX);
                    b[1] = clamp(b[1] + uy * push, minY, maxY);
                    moved = true;
                }
            }
            if (!moved) {
                return;
            }
        }
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    /** The middle value of every territory's distance to its nearest neighbour. */
    private static double typicalSpacing(List<double[]> sites) {
        double[] nearest = new double[sites.size()];
        for (int i = 0; i < sites.size(); i++) {
            nearest[i] = Double.MAX_VALUE;
            for (int j = 0; j < sites.size(); j++) {
                if (i != j) {
                    nearest[i] = Math.min(nearest[i], distance(sites.get(i), sites.get(j)));
                }
            }
        }
        Arrays.sort(nearest);
        return nearest.length == 0 ? 60 : nearest[nearest.length / 2];
    }

    /**
     * Scatters sea around the land on a staggered grid, wherever no territory is near. Sea is
     * also kept out of the space between two bordering territories, so that it never parts
     * them: they must keep a common border on the drawing.
     */
    private static void addSea(List<double[]> sites, int land, List<int[]> neighbours, double spacing, double left,
                               double top, double width, double height) {
        double step = spacing * 0.85;
        double clear = spacing * 0.95;
        int row = 0;
        for (double y = top - 2 * spacing; y <= top + height + 2 * spacing; y += step * 0.866, row++) {
            for (double x = left - 2 * spacing + (row % 2) * step / 2; x <= left + width + 2 * spacing; x += step) {
                double[] candidate = {x, y};
                boolean open = true;
                for (int i = 0; i < land && open; i++) {
                    open = distance(candidate, sites.get(i)) >= clear;
                }
                for (int k = 0; k < neighbours.size() && open; k++) {
                    double[] a = sites.get(neighbours.get(k)[0]);
                    double[] b = sites.get(neighbours.get(k)[1]);
                    open = distance(candidate, a) + distance(candidate, b) >= 1.5 * distance(a, b);
                }
                if (open) {
                    sites.add(candidate);
                }
            }
        }
    }

    /**
     * Cuts away the part of a polygon that is nearer to another site than to its own. The
     * edge left along the cut is remembered as lying against that other site.
     */
    private static void cut(List<double[]> corners, List<Integer> beyond, double[] own, double[] other, int otherIndex) {
        double nx = other[0] - own[0];
        double ny = other[1] - own[1];
        double mx = (own[0] + other[0]) / 2;
        double my = (own[1] + other[1]) / 2;
        int n = corners.size();
        double[] side = new double[n];
        boolean anyOutside = false;
        for (int k = 0; k < n; k++) {
            side[k] = (corners.get(k)[0] - mx) * nx + (corners.get(k)[1] - my) * ny;
            anyOutside |= side[k] > 0;
        }
        if (!anyOutside) {
            return;
        }
        List<double[]> keptCorners = new ArrayList<>();
        List<Integer> keptBeyond = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            int next = (k + 1) % n;
            double[] a = corners.get(k);
            double[] b = corners.get(next);
            boolean aInside = side[k] <= 0;
            boolean bInside = side[next] <= 0;
            if (aInside) {
                keptCorners.add(a);
                keptBeyond.add(beyond.get(k));
            }
            if (aInside != bInside) {
                double t = side[k] / (side[k] - side[next]);
                keptCorners.add(new double[] {a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1])});
                // Leaving the region: the next edge runs along the cut. Entering: back on the old edge.
                keptBeyond.add(aInside ? otherIndex : beyond.get(k));
            }
        }
        corners.clear();
        corners.addAll(keptCorners);
        beyond.clear();
        beyond.addAll(keptBeyond);
    }

    /** Puts the centre of a region at the centre of gravity of its polygon. */
    private static void placeCentre(Region region, List<double[]> corners) {
        double area = 0;
        double x = 0;
        double y = 0;
        for (int k = 0; k < corners.size(); k++) {
            double[] a = corners.get(k);
            double[] b = corners.get((k + 1) % corners.size());
            double cross = a[0] * b[1] - b[0] * a[1];
            area += cross;
            x += (a[0] + b[0]) * cross;
            y += (a[1] + b[1]) * cross;
        }
        if (Math.abs(area) < 1e-9) {
            region.x = corners.isEmpty() ? 0 : corners.get(0)[0];
            region.y = corners.isEmpty() ? 0 : corners.get(0)[1];
        } else {
            region.x = x / (3 * area);
            region.y = y / (3 * area);
        }
    }

    /**
     * Replaces a straight edge by a crooked line between the same two points, by repeatedly
     * pushing the middle of each piece sideways. The same seed always gives the same line.
     */
    private static List<double[]> roughen(double[] from, double[] to, long seed, double roughness) {
        List<double[]> line = new ArrayList<>();
        line.add(from);
        split(from, to, 3, roughness, new Random(seed), line);
        return line;
    }

    private static void split(double[] a, double[] b, int depth, double roughness, Random random, List<double[]> line) {
        double length = distance(a, b);
        if (depth == 0 || length < 16) {
            line.add(b);
            return;
        }
        double push = (random.nextDouble() - 0.5) * roughness * length;
        double[] middle = {(a[0] + b[0]) / 2 - (b[1] - a[1]) / length * push,
            (a[1] + b[1]) / 2 + (b[0] - a[0]) / length * push};
        split(a, middle, depth - 1, roughness, random, line);
        split(middle, b, depth - 1, roughness, random, line);
    }

    private static void trace(Path2D.Double path, List<double[]> line, boolean fromStart) {
        for (int k = 0; k < line.size(); k++) {
            double[] p = line.get(k);
            if (k == 0 && fromStart) {
                path.moveTo(p[0], p[1]);
            } else {
                path.lineTo(p[0], p[1]);
            }
        }
    }

    private static double distance(double[] a, double[] b) {
        return Math.hypot(a[0] - b[0], a[1] - b[1]);
    }
}
