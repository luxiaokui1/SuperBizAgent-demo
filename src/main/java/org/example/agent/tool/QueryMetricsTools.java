package org.example.agent.tool;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Prometheus alert query tool
 * Used to query active alert information from Prometheus
 */
@Component
public class QueryMetricsTools {

    private static final Logger logger = LoggerFactory.getLogger(QueryMetricsTools.class);

    /** Tool name constant, used for dynamically building prompts */
    public static final String TOOL_QUERY_PROMETHEUS_ALERTS = "queryPrometheusAlerts";

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${prometheus.base-url}")
    private String prometheusBaseUrl;

    @Value("${prometheus.timeout:10}")
    private int timeout;

    @Value("${prometheus.mock-enabled:false}")
    private boolean mockEnabled;

    private OkHttpClient httpClient;

    @jakarta.annotation.PostConstruct
    public void init() {
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(Duration.ofSeconds(timeout))
                .readTimeout(Duration.ofSeconds(timeout))
                .build();
        logger.info("QueryMetricsTools initialized successfully, Prometheus URL: {}, Mock mode: {}", prometheusBaseUrl, mockEnabled);
    }

    /**
     * Query active Prometheus alerts
     * This tool retrieves all currently active/firing alerts from the Prometheus alerting system,
     * including labels, annotations, state, and values
     */
    @Tool(description = "Query active alerts from Prometheus alerting system. " +
            "This tool retrieves all currently active/firing alerts including their labels, annotations, state, and values. " +
            "Use this tool when you need to check what alerts are currently firing, investigate alert conditions, or monitor alert status.")
    public String queryPrometheusAlerts() {
        logger.info("Starting Prometheus active alert query, Mock mode: {}", mockEnabled);

        try {
            List<SimplifiedAlert> simplifiedAlerts;

            if (mockEnabled) {
                // Mock mode: return simulated alert data linked to the documentation
                simplifiedAlerts = buildMockAlerts();
                logger.info("Using mock data, returning {} simulated alerts", simplifiedAlerts.size());
            } else {
                // Production mode: call the Prometheus Alerts API
                PrometheusAlertsResult result = fetchPrometheusAlerts();

                if (!"success".equals(result.getStatus())) {
                    return buildErrorResponse("Prometheus API returned a non-success status: " + result.getStatus(), result.getError());
                }

                // Convert to simplified format, keeping only the first occurrence for each alertname
                Set<String> seenAlertNames = new HashSet<>();
                simplifiedAlerts = new ArrayList<>();

                for (PrometheusAlert alert : result.getData().getAlerts()) {
                    String alertName = alert.getLabels().get("alertname");

                    // Skip if this alertname has already been seen
                    if (seenAlertNames.contains(alertName)) {
                        continue;
                    }

                    // Mark as seen
                    seenAlertNames.add(alertName);

                    SimplifiedAlert simplified = new SimplifiedAlert();
                    simplified.setAlertName(alertName);
                    simplified.setDescription(alert.getAnnotations().getOrDefault("description", ""));
                    simplified.setState(alert.getState());
                    simplified.setActiveAt(alert.getActiveAt());
                    simplified.setDuration(calculateDuration(alert.getActiveAt()));

                    simplifiedAlerts.add(simplified);
                }
            }

            // Build success response
            PrometheusAlertsOutput output = new PrometheusAlertsOutput();
            output.setSuccess(true);
            output.setAlerts(simplifiedAlerts);
            output.setMessage(String.format("Successfully retrieved %d active alerts", simplifiedAlerts.size()));

            String jsonResult = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(output);
            logger.info("Prometheus alert query completed: found {} alerts", simplifiedAlerts.size());

            return jsonResult;

        } catch (Exception e) {
            logger.error("Failed to query Prometheus alerts", e);
            return buildErrorResponse("Query failed", e.getMessage());
        }
    }

    /**
     * Build mock alert data
     * Corresponds to the alert types in the aiops-docs documentation:
     * - HighCPUUsage: CPU usage too high
     * - HighMemoryUsage: Memory usage too high
     * - HighDiskUsage: Disk usage too high
     * - ServiceUnavailable: Service unavailable
     * - SlowResponse: Response time too long
     */
    private List<SimplifiedAlert> buildMockAlerts() {
        List<SimplifiedAlert> alerts = new ArrayList<>();
        Instant now = Instant.now();

        // Alert 1: High CPU usage - active for ~25 minutes
        SimplifiedAlert cpuAlert = new SimplifiedAlert();
        cpuAlert.setAlertName("HighCPUUsage");
        cpuAlert.setDescription("CPU usage of service payment-service has continuously exceeded 80%, current value is 92%. " +
                "Instance: pod-payment-service-7d8f9c6b5-x2k4m, namespace: production");
        cpuAlert.setState("firing");
        Instant cpuActiveAt = now.minus(25, ChronoUnit.MINUTES);
        cpuAlert.setActiveAt(cpuActiveAt.toString());
        cpuAlert.setDuration(calculateDuration(cpuActiveAt.toString()));
        alerts.add(cpuAlert);

        // Alert 2: High memory usage - active for ~15 minutes
        SimplifiedAlert memoryAlert = new SimplifiedAlert();
        memoryAlert.setAlertName("HighMemoryUsage");
        memoryAlert.setDescription("Memory usage of service order-service has continuously exceeded 85%, current value is 91%. " +
                "JVM heap memory usage: 3.8GB/4GB, potential memory leak risk. " +
                "Instance: pod-order-service-5c7d8e9f1-m3n2p, namespace: production");
        memoryAlert.setState("firing");
        Instant memoryActiveAt = now.minus(15, ChronoUnit.MINUTES);
        memoryAlert.setActiveAt(memoryActiveAt.toString());
        memoryAlert.setDuration(calculateDuration(memoryActiveAt.toString()));
        alerts.add(memoryAlert);

        // Alert 3: Slow response - active for ~10 minutes
        SimplifiedAlert slowAlert = new SimplifiedAlert();
        slowAlert.setAlertName("SlowResponse");
        slowAlert.setDescription("P99 response time of service user-service has continuously exceeded 3 seconds, current value is 4.2 seconds. " +
                "Affected endpoints: /api/v1/users/profile, /api/v1/users/orders. " +
                "Possible causes: slow database queries or downstream service latency");
        slowAlert.setState("firing");
        Instant slowActiveAt = now.minus(10, ChronoUnit.MINUTES);
        slowAlert.setActiveAt(slowActiveAt.toString());
        slowAlert.setDuration(calculateDuration(slowActiveAt.toString()));
        alerts.add(slowAlert);

        return alerts;
    }

    /**
     * Fetch alert data from the Prometheus API
     */
    private PrometheusAlertsResult fetchPrometheusAlerts() throws Exception {
        String apiUrl = prometheusBaseUrl + "/api/v1/alerts";
        logger.debug("Requesting Prometheus API: {}", apiUrl);

        Request request = new Request.Builder()
                .url(apiUrl)
                .get()
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new RuntimeException("HTTP request failed: " + response.code());
            }

            String responseBody = response.body().string();
            return objectMapper.readValue(responseBody, PrometheusAlertsResult.class);
        }
    }

    /**
     * Calculate the duration from activeAt until now
     */
    private String calculateDuration(String activeAtStr) {
        try {
            Instant activeAt = Instant.parse(activeAtStr);
            Duration duration = Duration.between(activeAt, Instant.now());

            long hours = duration.toHours();
            long minutes = duration.toMinutes() % 60;
            long seconds = duration.getSeconds() % 60;

            if (hours > 0) {
                return String.format("%dh%dm%ds", hours, minutes, seconds);
            } else if (minutes > 0) {
                return String.format("%dm%ds", minutes, seconds);
            } else {
                return String.format("%ds", seconds);
            }
        } catch (Exception e) {
            logger.warn("Failed to parse time: {}", activeAtStr, e);
            return "unknown";
        }
    }

    /**
     * Build an error response
     */
    private String buildErrorResponse(String message, String error) {
        try {
            PrometheusAlertsOutput output = new PrometheusAlertsOutput();
            output.setSuccess(false);
            output.setMessage(message);
            output.setError(error);
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(output);
        } catch (Exception e) {
            return String.format("{\"success\":false,\"message\":\"%s\",\"error\":\"%s\"}", message, error);
        }
    }

    // ==================== Data Models ====================

    /**
     * Prometheus alert information structure
     */
    @Data
    public static class PrometheusAlert {
        private Map<String, String> labels;
        private Map<String, String> annotations;
        private String state;
        private String activeAt;
        private String value;
    }

    /**
     * Prometheus alert query result
     */
    @Data
    public static class PrometheusAlertsResult {
        private String status;
        private AlertsData data;
        private String error;
        private String errorType;
    }

    @Data
    public static class AlertsData {
        private List<PrometheusAlert> alerts = new ArrayList<>();
    }

    /**
     * Simplified alert information
     */
    @Data
    public static class SimplifiedAlert {
        @JsonProperty("alert_name")
        private String alertName;

        @JsonProperty("description")
        private String description;

        @JsonProperty("state")
        private String state;

        @JsonProperty("active_at")
        private String activeAt;

        @JsonProperty("duration")
        private String duration;
    }

    /**
     * Alert query output
     */
    @Data
    public static class PrometheusAlertsOutput {
        @JsonProperty("success")
        private boolean success;

        @JsonProperty("alerts")
        private List<SimplifiedAlert> alerts;

        @JsonProperty("message")
        private String message;

        @JsonProperty("error")
        private String error;
    }
}
