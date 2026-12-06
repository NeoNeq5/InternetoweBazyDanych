package pl.pwr.transit.transit.vehicles;

import pl.pwr.transit.transit.entity.VehicleType;

public record MpkVehiclePosition(
        long courseId,
        String line,
        VehicleType vehicleType,
        double lat,
        double lon
) {
}
