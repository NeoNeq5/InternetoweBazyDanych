package pl.pwr.transit.transit.vehicles;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import pl.pwr.transit.config.VehiclePositionProperties;
import pl.pwr.transit.transit.entity.Route;
import pl.pwr.transit.transit.entity.VehicleType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Component
public class HttpMpkVehicleClient {

    private static final Logger log = LoggerFactory.getLogger(HttpMpkVehicleClient.class);
    private static final double MIN_LAT = 50.0;
    private static final double MAX_LAT = 52.5;
    private static final double MIN_LON = 15.5;
    private static final double MAX_LON = 18.5;

    private final RestClient restClient;
    private final VehiclePositionProperties properties;
    private final ObjectMapper objectMapper;

    public HttpMpkVehicleClient(
            RestClient.Builder restClientBuilder,
            VehiclePositionProperties properties,
            ObjectMapper objectMapper
    ) {
        this.restClient = restClientBuilder.build();
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public List<MpkVehiclePosition> fetchPositions(List<Route> activeRoutes) {
        if (activeRoutes == null || activeRoutes.isEmpty()) {
            return List.of();
        }

        MultiValueMap<String, String> form = buildRequestForm(activeRoutes);
        if (form.isEmpty()) {
            return List.of();
        }

        byte[] body = restClient.post()
                .uri(properties.url())
                .header("User-Agent", properties.userAgent())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .accept(MediaType.APPLICATION_JSON, MediaType.ALL)
                .body(form)
                .retrieve()
                .body(byte[].class);

        if (body == null || body.length == 0) {
            return List.of();
        }

        return parseResponse(body);
    }

    static MultiValueMap<String, String> buildRequestForm(List<Route> activeRoutes) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        Set<String> tramLines = new LinkedHashSet<>();
        Set<String> busLines = new LinkedHashSet<>();

        for (Route route : activeRoutes) {
            if (route.getShortName() == null || route.getShortName().isBlank()) {
                continue;
            }
            String line = route.getShortName().trim().toLowerCase(Locale.ROOT);
            if (route.getVehicleType() == VehicleType.TRAM) {
                tramLines.add(line);
            } else {
                busLines.add(line);
            }
        }

        for (String line : tramLines) {
            form.add("busList[tram][]", line);
        }
        for (String line : busLines) {
            form.add("busList[bus][]", line);
        }
        return form;
    }

    List<MpkVehiclePosition> parseResponse(byte[] body) {
        JsonNode root = objectMapper.readTree(body);
        if (root == null || !root.isArray()) {
            log.warn("MPK vehicle position response was not a JSON array");
            return List.of();
        }

        Map<Long, MpkVehiclePosition> byCourseId = new LinkedHashMap<>();
        for (JsonNode item : root) {
            MpkVehiclePosition parsed = parseItem(item);
            if (parsed != null) {
                byCourseId.put(parsed.courseId(), parsed);
            }
        }
        return new ArrayList<>(byCourseId.values());
    }

    private static MpkVehiclePosition parseItem(JsonNode item) {
        if (item == null || !item.isObject()) {
            return null;
        }
        JsonNode courseNode = item.get("k");
        JsonNode nameNode = item.get("name");
        JsonNode typeNode = item.get("type");
        JsonNode latNode = item.get("x");
        JsonNode lonNode = item.get("y");

        if (courseNode == null || nameNode == null || latNode == null || lonNode == null) {
            return null;
        }
        if (!courseNode.canConvertToLong() || !latNode.isNumber() || !lonNode.isNumber()) {
            return null;
        }

        String line = nameNode.asString("").trim();
        if (line.isEmpty()) {
            return null;
        }

        double lat = latNode.asDouble();
        double lon = lonNode.asDouble();
        if (!Double.isFinite(lat) || !Double.isFinite(lon)) {
            return null;
        }
        if (lat < MIN_LAT || lat > MAX_LAT || lon < MIN_LON || lon > MAX_LON) {
            return null;
        }

        VehicleType vehicleType = VehicleType.fromCode(typeNode == null ? null : typeNode.asString(""));
        return new MpkVehiclePosition(courseNode.asLong(), line, vehicleType, lat, lon);
    }
}
