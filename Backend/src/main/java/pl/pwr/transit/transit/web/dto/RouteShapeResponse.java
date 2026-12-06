package pl.pwr.transit.transit.web.dto;

import java.util.List;

public record RouteShapeResponse(
        short directionId,
        /** Most common terminus of the direction, e.g. "BISKUPIN"; null when unknown. */
        String headsign,
        List<List<Double>> points
) {
}
