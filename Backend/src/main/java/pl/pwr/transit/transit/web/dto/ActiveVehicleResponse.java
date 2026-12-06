package pl.pwr.transit.transit.web.dto;

import pl.pwr.transit.transit.entity.ActiveVehicle;
import pl.pwr.transit.transit.entity.VehicleType;

import java.time.Instant;

public record ActiveVehicleResponse(
        long courseId,
        String line,
        String routeId,
        VehicleType vehicleType,
        double lat,
        double lon,
        /** Direction of travel on the line (0/1), null until it can be told from movement. */
        Short directionId,
        /** Terminus the vehicle is heading to, null when the direction is unknown. */
        String headsign,
        Instant updatedAt
) {

    public static ActiveVehicleResponse from(ActiveVehicle vehicle) {
        return new ActiveVehicleResponse(
                vehicle.getMpkCourseId(),
                vehicle.getLine(),
                vehicle.getRoute() != null ? vehicle.getRoute().getId() : null,
                vehicle.getVehicleType(),
                vehicle.getLat(),
                vehicle.getLon(),
                vehicle.getDirectionId(),
                vehicle.getHeadsign(),
                vehicle.getUpdatedAt()
        );
    }
}
