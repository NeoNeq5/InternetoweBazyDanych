package pl.pwr.transit.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "transit.vehicles")
public record VehiclePositionProperties(
        String url,
        boolean pollingEnabled,
        long pollIntervalMs,
        long initialDelayMs,
        long staleAfterSeconds,
        long historyRetentionMinutes,
        String userAgent
) {
}
