package pl.pwr.transit.transit.web.dto;

import pl.pwr.transit.transit.entity.VehicleType;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record DepartureResponse(
        String tripId,
        String routeId,
        String routeShortName,
        VehicleType vehicleType,
        short directionId,
        String headsign,
        String departureTime,
        long minutesUntil,
        /** GTFS service day the trip runs on (pass to /api/trips/{tripId}/stops). */
        LocalDate serviceDate,
        /** Local (Europe/Warsaw) departure date-time; may fall on the day after serviceDate. */
        LocalDateTime departureAt,
        /** Opaque keyset cursor; pass as {@code before}/{@code after} to page through departures. */
        String cursor
) {
}
