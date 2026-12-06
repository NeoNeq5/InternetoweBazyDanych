package pl.pwr.transit.transit.vehicles;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Tells which direction of a line a vehicle is travelling in, by projecting two of its GPS positions
 * onto the shape of every direction and picking the one along which the vehicle moves forward.
 * Distance to the shape alone is not enough: both directions often run on parallel tracks a few
 * metres apart.
 */
public final class RouteDirectionMatcher {

    /** Positions farther than this from a shape (e.g. on a detour) are not matched to it. */
    static final double MAX_OFFSET_METERS = 80;
    /** Minimum forward progress along a shape needed to trust the match. */
    static final double MIN_PROGRESS_METERS = 10;
    /** Two directions whose progress differs by less than this are treated as ambiguous. */
    static final double AMBIGUITY_MARGIN_METERS = 5;

    private static final double METERS_PER_DEGREE_LAT = 110_574;
    private static final double METERS_PER_DEGREE_LON_AT_EQUATOR = 111_320;

    private RouteDirectionMatcher() {
    }

    public record Point(double lat, double lon) {
    }

    /** Projection of a point onto a polyline: distance to it and position along it, in metres. */
    record Projection(double offset, double along) {
    }

    /** A route shape converted to local metric coordinates, with cumulative length per vertex. */
    public static final class Polyline {

        private final double lonScale;
        private final double[] xs;
        private final double[] ys;
        private final double[] cumulative;

        private Polyline(double lonScale, double[] xs, double[] ys, double[] cumulative) {
            this.lonScale = lonScale;
            this.xs = xs;
            this.ys = ys;
            this.cumulative = cumulative;
        }

        /** Builds a polyline from {@code [[lat, lon], ...]} points as stored in route_shapes. */
        public static Polyline of(List<List<Double>> points) {
            if (points.size() < 2) {
                throw new IllegalArgumentException("A route shape needs at least two points");
            }
            double lonScale = METERS_PER_DEGREE_LON_AT_EQUATOR * Math.cos(Math.toRadians(points.getFirst().get(0)));
            int n = points.size();
            double[] xs = new double[n];
            double[] ys = new double[n];
            double[] cumulative = new double[n];
            for (int i = 0; i < n; i++) {
                ys[i] = points.get(i).get(0) * METERS_PER_DEGREE_LAT;
                xs[i] = points.get(i).get(1) * lonScale;
                if (i > 0) {
                    cumulative[i] = cumulative[i - 1] + Math.hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]);
                }
            }
            return new Polyline(lonScale, xs, ys, cumulative);
        }

        Projection project(Point point) {
            double px = point.lon() * lonScale;
            double py = point.lat() * METERS_PER_DEGREE_LAT;
            double bestOffset = Double.MAX_VALUE;
            double bestAlong = 0;
            for (int i = 1; i < xs.length; i++) {
                double dx = xs[i] - xs[i - 1];
                double dy = ys[i] - ys[i - 1];
                double lengthSquared = dx * dx + dy * dy;
                double t = lengthSquared == 0
                        ? 0
                        : Math.clamp(((px - xs[i - 1]) * dx + (py - ys[i - 1]) * dy) / lengthSquared, 0, 1);
                double offset = Math.hypot(px - (xs[i - 1] + t * dx), py - (ys[i - 1] + t * dy));
                if (offset < bestOffset) {
                    bestOffset = offset;
                    bestAlong = cumulative[i - 1] + t * Math.sqrt(lengthSquared);
                }
            }
            return new Projection(bestOffset, bestAlong);
        }
    }

    /** Straight-line distance between two points in metres (good enough within a city). */
    public static double distanceMeters(Point a, Point b) {
        double lonScale = METERS_PER_DEGREE_LON_AT_EQUATOR * Math.cos(Math.toRadians((a.lat() + b.lat()) / 2));
        return Math.hypot((a.lon() - b.lon()) * lonScale, (a.lat() - b.lat()) * METERS_PER_DEGREE_LAT);
    }

    /**
     * Direction id whose shape the vehicle moved forward along between {@code previous} and
     * {@code current}; empty when no shape fits or the answer is ambiguous.
     * <p>
     * When only one direction's shape is near and the vehicle moves backward along it, the vehicle
     * travels the other direction (its stored shape is a variant that takes other streets there).
     */
    public static Optional<Short> match(Map<Short, Polyline> shapesByDirection, Point previous, Point current) {
        double moved = distanceMeters(previous, current);
        // Guards against the nearest segment jumping to another part of a looping shape.
        double maxPlausibleProgress = moved * 3 + 50;

        Short best = null;
        double bestProgress = Double.NEGATIVE_INFINITY;
        double runnerUpProgress = Double.NEGATIVE_INFINITY;
        Short onlyNearDirection = null;
        int nearShapes = 0;
        for (Map.Entry<Short, Polyline> entry : shapesByDirection.entrySet()) {
            Projection from = entry.getValue().project(previous);
            Projection to = entry.getValue().project(current);
            if (from.offset() > MAX_OFFSET_METERS || to.offset() > MAX_OFFSET_METERS) {
                continue;
            }
            double progress = to.along() - from.along();
            if (Math.abs(progress) > maxPlausibleProgress) {
                continue;
            }
            nearShapes++;
            onlyNearDirection = entry.getKey();
            if (progress > bestProgress) {
                runnerUpProgress = bestProgress;
                best = entry.getKey();
                bestProgress = progress;
            } else {
                runnerUpProgress = Math.max(runnerUpProgress, progress);
            }
        }

        if (best != null
                && bestProgress >= MIN_PROGRESS_METERS
                && bestProgress - runnerUpProgress >= AMBIGUITY_MARGIN_METERS) {
            return Optional.of(best);
        }
        if (nearShapes == 1 && bestProgress <= -MIN_PROGRESS_METERS && shapesByDirection.size() == 2) {
            Short nearDirection = onlyNearDirection;
            return shapesByDirection.keySet().stream()
                    .filter(direction -> !direction.equals(nearDirection))
                    .findFirst();
        }
        return Optional.empty();
    }
}
