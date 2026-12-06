package pl.pwr.transit.transit.vehicles;

import org.junit.jupiter.api.Test;
import pl.pwr.transit.transit.vehicles.RouteDirectionMatcher.Point;
import pl.pwr.transit.transit.vehicles.RouteDirectionMatcher.Polyline;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RouteDirectionMatcherTest {

    // An east-west street: direction 0 runs eastbound, direction 1 westbound on a track ~3 m north.
    private static final Polyline EASTBOUND = Polyline.of(List.of(
            List.of(51.10000, 17.000), List.of(51.10000, 17.010), List.of(51.10000, 17.020)));
    private static final Polyline WESTBOUND = Polyline.of(List.of(
            List.of(51.10003, 17.020), List.of(51.10003, 17.010), List.of(51.10003, 17.000)));
    private static final Map<Short, Polyline> LINE = Map.of((short) 0, EASTBOUND, (short) 1, WESTBOUND);

    @Test
    void movingEastMatchesEastboundDirection() {
        assertEquals(Optional.of((short) 0), RouteDirectionMatcher.match(
                LINE, new Point(51.10001, 17.0050), new Point(51.10002, 17.0065)));
    }

    @Test
    void movingWestMatchesWestboundDirectionEvenOnTheOtherTrack() {
        assertEquals(Optional.of((short) 1), RouteDirectionMatcher.match(
                LINE, new Point(51.10000, 17.0080), new Point(51.10000, 17.0060)));
    }

    @Test
    void tooLittleMovementIsNotTrusted() {
        assertTrue(RouteDirectionMatcher.match(
                LINE, new Point(51.10001, 17.00500), new Point(51.10001, 17.00510)).isEmpty());
    }

    @Test
    void positionsFarFromTheRouteAreNotMatched() {
        // ~550 m north of the street, e.g. a detour.
        assertTrue(RouteDirectionMatcher.match(
                LINE, new Point(51.10500, 17.0050), new Point(51.10500, 17.0070)).isEmpty());
    }

    @Test
    void twoShapesAgreeingOnMovementAreAmbiguous() {
        Map<Short, Polyline> sameWay = Map.of((short) 0, EASTBOUND, (short) 1, EASTBOUND);
        assertTrue(RouteDirectionMatcher.match(
                sameWay, new Point(51.10000, 17.0050), new Point(51.10000, 17.0070)).isEmpty());
    }

    @Test
    void movingBackwardAlongTheOnlyNearbyShapeMeansTheOtherDirection() {
        // Direction 1's stored variant takes other streets (~1 km north) on this stretch.
        Polyline westboundElsewhere = Polyline.of(List.of(
                List.of(51.10900, 17.020), List.of(51.10900, 17.000)));
        Map<Short, Polyline> line = Map.of((short) 0, EASTBOUND, (short) 1, westboundElsewhere);

        assertEquals(Optional.of((short) 1), RouteDirectionMatcher.match(
                line, new Point(51.10000, 17.0080), new Point(51.10000, 17.0060)));
    }

    @Test
    void movingBackwardOnASingleDirectionLineIsNotMatched() {
        assertTrue(RouteDirectionMatcher.match(
                Map.of((short) 0, EASTBOUND), new Point(51.10000, 17.0080), new Point(51.10000, 17.0060)).isEmpty());
    }

    @Test
    void measuresDistanceInMeters() {
        // 0.01 degree of longitude at 51.1°N is about 698 m.
        double meters = RouteDirectionMatcher.distanceMeters(new Point(51.1, 17.00), new Point(51.1, 17.01));
        assertEquals(698, meters, 2);
    }
}
