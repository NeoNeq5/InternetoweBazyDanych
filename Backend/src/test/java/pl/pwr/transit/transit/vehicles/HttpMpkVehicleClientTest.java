package pl.pwr.transit.transit.vehicles;

import org.junit.jupiter.api.Test;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import pl.pwr.transit.config.VehiclePositionProperties;
import pl.pwr.transit.transit.entity.Route;
import pl.pwr.transit.transit.entity.VehicleType;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HttpMpkVehicleClientTest {

    @Test
    void buildsLowercaseFormGroupedByVehicleType() {
        Route tram = new Route();
        tram.setId("0");
        tram.setShortName("0");
        tram.setVehicleType(VehicleType.TRAM);

        Route bus = new Route();
        bus.setId("A");
        bus.setShortName("A");
        bus.setVehicleType(VehicleType.BUS);

        MultiValueMap<String, String> form = HttpMpkVehicleClient.buildRequestForm(List.of(tram, bus));

        assertEquals(List.of("0"), form.get("busList[tram][]"));
        assertEquals(List.of("a"), form.get("busList[bus][]"));
    }

    @Test
    void parsesValidVehiclesAndDropsInvalidCoordinatesOrDuplicates() {
        HttpMpkVehicleClient client = new HttpMpkVehicleClient(
                RestClient.builder(),
                new VehiclePositionProperties("https://mpk.wroc.pl/bus_position", true, 15000, 3000, 120, 60, "test"),
                JsonMapper.builder().build()
        );

        String json = """
                [
                  {"name":"a","type":"bus","y":16.97668,"x":51.089867,"k":101},
                  {"name":"a","type":"bus","y":16.98000,"x":51.090000,"k":101},
                  {"name":"0","type":"tram","y":17.03548,"x":51.100048,"k":202},
                  {"name":"99","type":"bus","y":0.0,"x":0.0,"k":303},
                  {"name":"","type":"bus","y":17.0,"x":51.1,"k":404}
                ]
                """;

        List<MpkVehiclePosition> parsed = client.parseResponse(json.getBytes(StandardCharsets.UTF_8));

        assertEquals(2, parsed.size());
        assertEquals(101L, parsed.get(0).courseId());
        assertEquals(51.090000, parsed.get(0).lat(), 1e-6);
        assertEquals(VehicleType.BUS, parsed.get(0).vehicleType());
        assertEquals(202L, parsed.get(1).courseId());
        assertEquals(VehicleType.TRAM, parsed.get(1).vehicleType());
    }
}
