package pl.pwr.transit.transit.web;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pl.pwr.transit.transit.service.TransitQueryService;
import pl.pwr.transit.transit.web.dto.TripStopResponse;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/trips")
public class TripController {

    private final TransitQueryService transitQueryService;

    public TripController(TransitQueryService transitQueryService) {
        this.transitQueryService = transitQueryService;
    }

    @GetMapping("/{tripId}/stops")
    public List<TripStopResponse> stopsForTrip(
            @PathVariable String tripId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate serviceDate
    ) {
        return transitQueryService.stopsForTrip(tripId, serviceDate);
    }
}
