package pl.pwr.transit.transit.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pl.pwr.transit.transit.service.VehiclePositionService;
import pl.pwr.transit.transit.web.dto.ActiveVehicleResponse;

import java.util.List;

@RestController
@RequestMapping("/api/vehicles")
public class VehicleController {

    private final VehiclePositionService vehiclePositionService;

    public VehicleController(VehiclePositionService vehiclePositionService) {
        this.vehiclePositionService = vehiclePositionService;
    }

    @GetMapping
    public List<ActiveVehicleResponse> listVehicles(
            @RequestParam(required = false) String routeId,
            @RequestParam(required = false) String stopId
    ) {
        return vehiclePositionService.findVehicles(routeId, stopId);
    }
}
