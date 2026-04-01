package org.example.agent.tool;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Log query tool
 * Used to query log information from CLS (Cloud Log Service)
 * Supports mock mode, providing simulated log data linked to alerts
 */
@Component
public class QueryLogsTools {

    private static final Logger logger = LoggerFactory.getLogger(QueryLogsTools.class);

    /** Tool name constants, used for dynamically building prompts */
    public static final String TOOL_QUERY_LOGS = "queryLogs";
    public static final String TOOL_GET_AVAILABLE_LOG_TOPICS = "getAvailableLogTopics";

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${cls.mock-enabled:false}")
    private boolean mockEnabled;

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.of("Asia/Shanghai"));

    @jakarta.annotation.PostConstruct
    public void init() {
        logger.info("QueryLogsTools initialized successfully, Mock mode: {}", mockEnabled);
    }

    /**
     * Get the list of available log topics
     * Call this before querying logs to learn which log topics are available
     */
    @Tool(description = "Get all available log topics and their descriptions. " +
            "Call this tool first before querying logs to understand what log topics are available. " +
            "Returns a list of log topics with their names, descriptions, and example queries.")
    public String getAvailableLogTopics() {
        logger.info("Getting list of available log topics");

        try {
            List<LogTopicInfo> topics = new ArrayList<>();

            // System metrics logs
            LogTopicInfo systemMetrics = new LogTopicInfo();
            systemMetrics.setTopicName("system-metrics");
            systemMetrics.setDescription("System metrics logs, including CPU, memory, disk usage, and other system resource monitoring data");
            systemMetrics.setExampleQueries(List.of(
                    "cpu_usage:>80",
                    "memory_usage:>85",
                    "disk_usage:>90",
                    "level:WARN AND service:payment-service"
            ));
            systemMetrics.setRelatedAlerts(List.of("HighCPUUsage", "HighMemoryUsage", "HighDiskUsage"));
            topics.add(systemMetrics);

            // Application logs
            LogTopicInfo applicationLogs = new LogTopicInfo();
            applicationLogs.setTopicName("application-logs");
            applicationLogs.setDescription("Application logs, including error logs, warning logs, slow request logs, and downstream dependency call logs");
            applicationLogs.setExampleQueries(List.of(
                    "level:ERROR",
                    "level:FATAL",
                    "http_status:500",
                    "response_time:>3000",
                    "slow",
                    "downstream OR redis OR database OR mq"
            ));
            applicationLogs.setRelatedAlerts(List.of("ServiceUnavailable", "SlowResponse", "HighMemoryUsage"));
            topics.add(applicationLogs);

            // Database slow query logs
            LogTopicInfo dbSlowQuery = new LogTopicInfo();
            dbSlowQuery.setTopicName("database-slow-query");
            dbSlowQuery.setDescription("Database slow query logs, containing SQL queries with long execution times; useful for analyzing database performance issues");
            dbSlowQuery.setExampleQueries(List.of(
                    "query_time:>2",
                    "table:orders",
                    "query_type:SELECT",
                    "*"  // Query all slow queries
            ));
            dbSlowQuery.setRelatedAlerts(List.of("SlowResponse", "ServiceUnavailable"));
            topics.add(dbSlowQuery);

            // System event logs
            LogTopicInfo systemEvents = new LogTopicInfo();
            systemEvents.setTopicName("system-events");
            systemEvents.setDescription("System event logs, including Kubernetes Pod restarts, OOM kills, container crashes, and other system-level events");
            systemEvents.setExampleQueries(List.of(
                    "restart OR crash",
                    "oom_kill",
                    "event_type:PodRestart",
                    "reason:OOMKilled"
            ));
            systemEvents.setRelatedAlerts(List.of("ServiceUnavailable", "HighMemoryUsage"));
            topics.add(systemEvents);

            // Build output
            LogTopicsOutput output = new LogTopicsOutput();
            output.setSuccess(true);
            output.setTopics(topics);
            output.setAvailableRegions(List.of("ap-guangzhou", "ap-shanghai", "ap-beijing", "ap-chengdu"));
            output.setDefaultRegion("ap-guangzhou");

            output.setMessage(String.format("There are %d available log topics. It is recommended to use the default region 'ap-guangzhou' or omit the region parameter", topics.size()));

            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(output);

        } catch (Exception e) {
            logger.error("Failed to get log topic list", e);
            return "{\"success\":false,\"message\":\"Failed to get log topic list: " + e.getMessage() + "\"}";
        }
    }

    /**
     * Query logs
     * Query logs matching specified conditions from the Cloud Log Service
     *
     * @param region   Region, e.g. ap-guangzhou
     * @param logTopic Log topic, e.g. system-metrics, application-logs
     * @param query    Query condition, e.g. level:ERROR OR cpu_usage:>80
     * @param limit    Number of log entries to return, default 20
     */
    // Valid region list
    private static final List<String> VALID_REGIONS = List.of(
            "ap-guangzhou", "ap-shanghai", "ap-beijing", "ap-chengdu"
    );

    private static final String DEFAULT_REGION = "ap-guangzhou";

    @Tool(description = "Query logs from Cloud Log Service (CLS). " +
            "Use this tool to search application logs, system metrics, and other log data. " +
            "IMPORTANT: Before calling this tool, you should call getAvailableLogTopics to understand what log topics are available. " +
            "Available log topics: " +
            "1) 'system-metrics' - System metrics logs (CPU, memory, disk usage, etc. Related to HighCPUUsage, HighMemoryUsage, HighDiskUsage alerts); " +
            "2) 'application-logs' - Application logs (error logs, slow request logs, downstream dependency logs. Related to ServiceUnavailable, SlowResponse alerts); " +
            "3) 'database-slow-query' - Database slow query logs (SQL queries with long execution time. Related to SlowResponse alerts); " +
            "4) 'system-events' - System event logs (Pod restart, OOM Kill, container crash. Related to ServiceUnavailable, HighMemoryUsage alerts). " +
            "logTopic (required, one of the above topics or their CLS topicId), " +
            "query (optional, defaults to a curated search if empty), " +
            "limit (optional, default 20, max 100).")
    public String queryLogs(
            @ToolParam(description = "Region, options: ap-guangzhou, ap-shanghai, ap-beijing, ap-chengdu. Default: ap-guangzhou") String region,
            @ToolParam(description = "Log topic, e.g. system-metrics, application-logs, database-slow-query, system-events; also supports CLS TopicId") String logTopic,
            @ToolParam(description = "Query condition, supports Lucene syntax, e.g. level:ERROR OR cpu_usage:>80; returns the last 5 core logs for the topic if empty") String query,
            @ToolParam(description = "Number of log entries to return, default 20, max 100") Integer limit) {

        int actualLimit = (limit == null || limit <= 0) ? 20 : Math.min(limit, 100);

        String safeQuery = query == null ? "" : query;

        try {
            List<LogEntry> logEntries;

            if (mockEnabled) {
                // Mock mode: return simulated log data linked to alerts
                logEntries = buildMockLogs(region, logTopic, safeQuery, actualLimit);
                logger.info("Using mock data, returning {} log entries", logEntries.size());
            } else {
                // Production mode: call the CLS API (interface reserved for future implementation)
                return buildErrorResponse("Real CLS query is not yet implemented; please enable mock mode for testing");
            }

            // Build success response
            QueryLogsOutput output = new QueryLogsOutput();
            output.setSuccess(!logEntries.isEmpty());
            output.setRegion(region);
            output.setLogTopic(logTopic);
            output.setQuery(safeQuery.isBlank() ? "DEFAULT_QUERY" : safeQuery);
            output.setLogs(logEntries);
            output.setTotal(logEntries.size());
            output.setMessage(logEntries.isEmpty() ? "No matching logs found" : String.format("Successfully retrieved %d log entries", logEntries.size()));

            String jsonResult = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(output);
            logger.info("Log query completed: found {} entries", logEntries.size());

            return jsonResult;

        } catch (Exception e) {
            logger.error("Failed to query logs", e);
            return buildErrorResponse("Query failed: " + e.getMessage());
        }
    }

    /**
     * Build mock log data
     * Returns simulated data linked to alerts based on the log topic and query condition
     */
    private List<LogEntry> buildMockLogs(String region, String logTopic, String query, int limit) {
        List<LogEntry> logs = new ArrayList<>();
        Instant now = Instant.now();

        String safeTopic = logTopic == null ? "system-metrics" : logTopic.toLowerCase();
        String normalizedQuery = query == null ? "" : query.toLowerCase();

        // Generate mock data based on log topic and query condition
        switch (safeTopic) {

            case "system-metrics":
                logs.addAll(buildSystemMetricsLogs(now, normalizedQuery, limit));
                break;
            case "application-logs":
                logs.addAll(buildApplicationLogs(now, normalizedQuery, limit));
                break;
            case "database-slow-query":
                logs.addAll(buildDatabaseSlowQueryLogs(now, normalizedQuery, limit));
                break;
            case "system-events":
                logs.addAll(buildSystemEventsLogs(now, normalizedQuery, limit));
                break;
            default:
                logs.addAll(buildGenericLogs(now, normalizedQuery, limit));
        }

        if (logs.isEmpty()) {
            logs.addAll(buildGenericLogs(now, normalizedQuery, limit));
        }

        // Limit the number of returned entries
        if (logs.size() > limit) {
            logs = logs.subList(0, limit);
        }

        return logs;
    }

    /**
     * Build system metrics logs (linked to CPU, memory, and disk alerts)
     */
    private List<LogEntry> buildSystemMetricsLogs(Instant now, String query, int limit) {
        List<LogEntry> logs = new ArrayList<>();

        // CPU-related logs
        if (query.contains("cpu") || query.contains(">80")) {

            for (int i = 0; i < 5; i++) {
                LogEntry log = new LogEntry();
                log.setTimestamp(FORMATTER.format(now.minus(i * 2, ChronoUnit.MINUTES)));
                log.setLevel("WARN");
                log.setService("payment-service");
                log.setInstance("pod-payment-service-7d8f9c6b5-x2k4m");
                log.setMessage(String.format("High CPU usage: %.1f%%, process: java (PID: 1), thread count: 245", 92.0 - i * 1.5));
                log.setMetrics(Map.of(
                        "cpu_usage", String.format("%.1f", 92.0 - i * 1.5),
                        "cpu_cores", "4",
                        "load_average_1m", "3.82",
                        "load_average_5m", "3.65",
                        "top_process", "java",
                        "process_threads", "245"
                ));
                logs.add(log);
            }
        }

        // Memory-related logs
        if (query.contains("memory") || query.contains(">85") || query.contains("oom")) {

            for (int i = 0; i < 5; i++) {
                LogEntry log = new LogEntry();
                log.setTimestamp(FORMATTER.format(now.minus(i * 3, ChronoUnit.MINUTES)));
                log.setLevel("WARN");
                log.setService("order-service");
                log.setInstance("pod-order-service-5c7d8e9f1-m3n2p");
                log.setMessage(String.format("High memory usage: %.1f%%, JVM heap: %.1fGB/4GB, GC count: %d",
                        91.0 - i * 1.2, 3.8 - i * 0.1, 128 - i * 5));
                log.setMetrics(Map.of(
                        "memory_usage", String.format("%.1f", 91.0 - i * 1.2),
                        "jvm_heap_used", String.format("%.1fGB", 3.8 - i * 0.1),
                        "jvm_heap_max", "4GB",
                        "gc_count", String.valueOf(128 - i * 5),
                        "gc_time_ms", String.valueOf(1250 + i * 50)
                ));
                logs.add(log);
            }

            // Add GC warning log
            LogEntry gcLog = new LogEntry();
            gcLog.setTimestamp(FORMATTER.format(now.minus(8, ChronoUnit.MINUTES)));
            gcLog.setLevel("WARN");
            gcLog.setService("order-service");
            gcLog.setInstance("pod-order-service-5c7d8e9f1-m3n2p");
            gcLog.setMessage("Frequent Full GC warning: 15 Full GCs occurred in the past 10 minutes, average duration 850ms; recommend checking for memory leaks");
            gcLog.setMetrics(Map.of(
                    "full_gc_count", "15",
                    "avg_gc_time_ms", "850",
                    "survivor_space", "95%",
                    "old_gen", "89%"
            ));
            logs.add(gcLog);
        }

        // Disk-related logs
        if (query.contains("disk") || query.contains("filesystem")) {

            for (int i = 0; i < 3; i++) {
                LogEntry log = new LogEntry();
                log.setTimestamp(FORMATTER.format(now.minus(i * 5, ChronoUnit.MINUTES)));
                log.setLevel("WARN");
                log.setService("log-collector");
                log.setInstance("node-worker-01");
                log.setMessage(String.format("Disk usage alert: /data partition usage %.1f%%, available space: %.1fGB",
                        85.0 + i * 2, 15.0 - i * 2));
                log.setMetrics(Map.of(
                        "disk_usage", String.format("%.1f%%", 85.0 + i * 2),
                        "disk_available", String.format("%.1fGB", 15.0 - i * 2),
                        "disk_total", "100GB",
                        "mount_point", "/data",
                        "largest_dir", "/data/logs"
                ));
                logs.add(log);
            }
        }

        return logs;
    }

    /**
     * Build application logs (linked to service unavailable and slow response alerts)
     */
    private List<LogEntry> buildApplicationLogs(Instant now, String query, int limit) {
        List<LogEntry> logs = new ArrayList<>();

        // ERROR-level logs
        if (query.contains("error") || query.contains("fatal") || query.contains("500")) {

            // Database connection error
            LogEntry dbError = new LogEntry();
            dbError.setTimestamp(FORMATTER.format(now.minus(5, ChronoUnit.MINUTES)));
            dbError.setLevel("ERROR");
            dbError.setService("order-service");
            dbError.setInstance("pod-order-service-5c7d8e9f1-m3n2p");
            dbError.setMessage("Database connection pool exhausted: Cannot acquire connection from pool, " +
                    "active: 50/50, waiting: 23, timeout: 30000ms");
            dbError.setMetrics(Map.of(
                    "error_type", "ConnectionPoolExhaustedException",
                    "pool_active", "50",
                    "pool_max", "50",
                    "waiting_threads", "23"
            ));
            logs.add(dbError);

            // OOM error
            LogEntry oomError = new LogEntry();
            oomError.setTimestamp(FORMATTER.format(now.minus(12, ChronoUnit.MINUTES)));
            oomError.setLevel("FATAL");
            oomError.setService("order-service");
            oomError.setInstance("pod-order-service-5c7d8e9f1-m3n2p");
            oomError.setMessage("java.lang.OutOfMemoryError: Java heap space at " +
                    "com.example.order.service.OrderService.processLargeOrder(OrderService.java:156)");
            oomError.setMetrics(Map.of(
                    "error_type", "OutOfMemoryError",
                    "heap_used", "3.9GB",
                    "heap_max", "4GB",
                    "stack_trace", "OrderService.processLargeOrder -> OrderRepository.findByCondition -> HikariPool.getConnection"
            ));
            logs.add(oomError);

            // HTTP 500 errors
            for (int i = 0; i < 3; i++) {
                LogEntry httpError = new LogEntry();
                httpError.setTimestamp(FORMATTER.format(now.minus(3 + i, ChronoUnit.MINUTES)));
                httpError.setLevel("ERROR");
                httpError.setService("user-service");
                httpError.setInstance("pod-user-service-8e9f0a1b2-k5j6h");
                httpError.setMessage(String.format("HTTP 500 Internal Server Error: /api/v1/users/profile, " +
                        "duration: %dms, error: Database query timeout", 5200 + i * 300));
                httpError.setMetrics(Map.of(
                        "http_status", "500",
                        "uri", "/api/v1/users/profile",
                        "method", "GET",
                        "duration_ms", String.valueOf(5200 + i * 300),
                        "error_cause", "QueryTimeoutException"
                ));
                logs.add(httpError);
            }
        }

        // Slow response logs
        if (query.contains("response_time") || query.contains("slow") || query.contains(">3000")) {

            for (int i = 0; i < 5; i++) {
                LogEntry slowLog = new LogEntry();
                slowLog.setTimestamp(FORMATTER.format(now.minus(i * 2, ChronoUnit.MINUTES)));
                slowLog.setLevel("WARN");
                slowLog.setService("user-service");
                slowLog.setInstance("pod-user-service-8e9f0a1b2-k5j6h");
                slowLog.setMessage(String.format("Slow request warning: %s, response time: %dms, threshold: 3000ms",
                        i % 2 == 0 ? "/api/v1/users/profile" : "/api/v1/users/orders",
                        4200 - i * 150));
                slowLog.setMetrics(Map.of(
                        "uri", i % 2 == 0 ? "/api/v1/users/profile" : "/api/v1/users/orders",
                        "response_time_ms", String.valueOf(4200 - i * 150),
                        "threshold_ms", "3000",
                        "db_time_ms", String.valueOf(3800 - i * 100),
                        "cache_hit", "false"
                ));
                logs.add(slowLog);
            }
        }

        // Downstream service dependency logs
        if (query.contains("downstream") || query.contains("redis") ||
            query.contains("database") || query.contains("mq")) {

            LogEntry redisError = new LogEntry();
            redisError.setTimestamp(FORMATTER.format(now.minus(7, ChronoUnit.MINUTES)));
            redisError.setLevel("ERROR");
            redisError.setService("payment-service");
            redisError.setInstance("pod-payment-service-7d8f9c6b5-x2k4m");
            redisError.setMessage("Redis connection timeout: unable to connect to Redis cluster, node: redis-cluster-01:6379, timeout: 3000ms");
            redisError.setMetrics(Map.of(
                    "dependency", "redis",
                    "host", "redis-cluster-01:6379",
                    "timeout_ms", "3000",
                    "retry_count", "3"
            ));
            logs.add(redisError);

            LogEntry mqError = new LogEntry();
            mqError.setTimestamp(FORMATTER.format(now.minus(9, ChronoUnit.MINUTES)));
            mqError.setLevel("WARN");
            mqError.setService("order-service");
            mqError.setInstance("pod-order-service-5c7d8e9f1-m3n2p");
            mqError.setMessage("Message queue backlog warning: queue order-process-queue has 15,823 pending messages, consumption rate declining");
            mqError.setMetrics(Map.of(
                    "dependency", "rabbitmq",
                    "queue", "order-process-queue",
                    "pending_messages", "15823",
                    "consumer_count", "3"
            ));
            logs.add(mqError);
        }

        return logs;
    }

    /**
     * Build database slow query logs (linked to slow response alerts)
     */
    private List<LogEntry> buildDatabaseSlowQueryLogs(Instant now, String query, int limit) {
        List<LogEntry> logs = new ArrayList<>();

        // Slow query logs
        LogEntry slowQuery1 = new LogEntry();
        slowQuery1.setTimestamp(FORMATTER.format(now.minus(3, ChronoUnit.MINUTES)));
        slowQuery1.setLevel("WARN");
        slowQuery1.setService("mysql");
        slowQuery1.setInstance("mysql-primary-01");
        slowQuery1.setMessage("Slow query: SELECT * FROM orders WHERE user_id = ? AND status IN (?, ?, ?) " +
                "ORDER BY created_at DESC LIMIT 100, execution time: 3.2s, rows examined: 1,245,678");
        slowQuery1.setMetrics(Map.of(
                "query_time_sec", "3.2",
                "rows_examined", "1245678",
                "rows_returned", "100",
                "index_used", "idx_user_id",
                "table", "orders",
                "query_type", "SELECT"
        ));
        logs.add(slowQuery1);

        LogEntry slowQuery2 = new LogEntry();
        slowQuery2.setTimestamp(FORMATTER.format(now.minus(6, ChronoUnit.MINUTES)));
        slowQuery2.setLevel("WARN");
        slowQuery2.setService("mysql");
        slowQuery2.setInstance("mysql-primary-01");
        slowQuery2.setMessage("Slow query: SELECT u.*, p.* FROM users u LEFT JOIN user_profiles p ON u.id = p.user_id " +
                "WHERE u.last_login > ?, execution time: 2.8s, full table scan");
        slowQuery2.setMetrics(Map.of(
                "query_time_sec", "2.8",
                "rows_examined", "856234",
                "rows_returned", "45678",
                "index_used", "NONE",
                "table", "users, user_profiles",
                "query_type", "SELECT",
                "warning", "Full table scan detected"
        ));
        logs.add(slowQuery2);

        LogEntry slowQuery3 = new LogEntry();
        slowQuery3.setTimestamp(FORMATTER.format(now.minus(8, ChronoUnit.MINUTES)));
        slowQuery3.setLevel("WARN");
        slowQuery3.setService("mysql");
        slowQuery3.setInstance("mysql-primary-01");
        slowQuery3.setMessage("Slow query: UPDATE orders SET status = ? WHERE created_at < ? AND status = ?, " +
                "execution time: 4.5s, lock wait time: 2.1s");
        slowQuery3.setMetrics(Map.of(
                "query_time_sec", "4.5",
                "lock_time_sec", "2.1",
                "rows_affected", "23456",
                "table", "orders",
                "query_type", "UPDATE",
                "warning", "High lock contention"
        ));
        logs.add(slowQuery3);

        return logs;
    }

    /**
     * Build system event logs (linked to service unavailable alerts)
     */
    private List<LogEntry> buildSystemEventsLogs(Instant now, String query, int limit) {
        List<LogEntry> logs = new ArrayList<>();

        // Service restart events
        if (query.contains("restart") || query.contains("crash") ||
            query.contains("oom_kill")) {

            LogEntry restartEvent = new LogEntry();
            restartEvent.setTimestamp(FORMATTER.format(now.minus(15, ChronoUnit.MINUTES)));
            restartEvent.setLevel("WARN");
            restartEvent.setService("kubernetes");
            restartEvent.setInstance("kube-controller-manager");
            restartEvent.setMessage("Pod restart event: pod-order-service-5c7d8e9f1-m3n2p, reason: OOMKilled, " +
                    "container exit code: 137, restart count: 3");
            restartEvent.setMetrics(Map.of(
                    "event_type", "PodRestart",
                    "pod", "pod-order-service-5c7d8e9f1-m3n2p",
                    "reason", "OOMKilled",
                    "exit_code", "137",
                    "restart_count", "3",
                    "namespace", "production"
            ));
            logs.add(restartEvent);

            LogEntry oomKillEvent = new LogEntry();
            oomKillEvent.setTimestamp(FORMATTER.format(now.minus(16, ChronoUnit.MINUTES)));
            oomKillEvent.setLevel("ERROR");
            oomKillEvent.setService("kernel");
            oomKillEvent.setInstance("node-worker-02");
            oomKillEvent.setMessage("OOM Killer triggered: process java (PID: 12345) was killed, " +
                    "memory used: 3.9GB, memory limit: 4GB");
            oomKillEvent.setMetrics(Map.of(
                    "event_type", "OOMKill",
                    "process", "java",
                    "pid", "12345",
                    "memory_used", "3.9GB",
                    "memory_limit", "4GB",
                    "cgroup", "/kubepods/pod-order-service"
            ));
            logs.add(oomKillEvent);
        }

        return logs;
    }

    /**
     * Build generic logs
     */
    private List<LogEntry> buildGenericLogs(Instant now, String query, int limit) {
        List<LogEntry> logs = new ArrayList<>();

        for (int i = 0; i < Math.min(limit, 10); i++) {
            LogEntry log = new LogEntry();
            log.setTimestamp(FORMATTER.format(now.minus(i, ChronoUnit.MINUTES)));
            log.setLevel(i % 3 == 0 ? "ERROR" : (i % 3 == 1 ? "WARN" : "INFO"));
            log.setService("generic-service");
            log.setInstance("instance-" + i);
            log.setMessage("Log message #" + i + ", query condition: " + query);
            log.setMetrics(new HashMap<>());
            logs.add(log);
        }

        return logs;
    }

    /**
     * Build an error response
     */
    private String buildErrorResponse(String message) {
        try {
            QueryLogsOutput output = new QueryLogsOutput();
            output.setSuccess(false);
            output.setMessage(message);
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(output);
        } catch (Exception e) {
            return String.format("{\"success\":false,\"message\":\"%s\"}", message);
        }
    }

    // ==================== Data Models ====================

    /**
     * Log entry
     */
    @Data
    public static class LogEntry {
        @JsonProperty("timestamp")
        private String timestamp;

        @JsonProperty("level")
        private String level;

        @JsonProperty("service")
        private String service;

        @JsonProperty("instance")
        private String instance;

        @JsonProperty("message")
        private String message;

        @JsonProperty("metrics")
        private Map<String, String> metrics;
    }

    /**
     * Log query output
     */
    @Data
    public static class QueryLogsOutput {
        @JsonProperty("success")
        private boolean success;

        @JsonProperty("region")
        private String region;

        @JsonProperty("log_topic")
        private String logTopic;

        @JsonProperty("query")
        private String query;

        @JsonProperty("logs")
        private List<LogEntry> logs;

        @JsonProperty("total")
        private int total;

        @JsonProperty("message")
        private String message;
    }

    /**
     * Log topic information
     */
    @Data
    public static class LogTopicInfo {
        @JsonProperty("topic_name")
        private String topicName;

        @JsonProperty("description")
        private String description;

        @JsonProperty("example_queries")
        private List<String> exampleQueries;

        @JsonProperty("related_alerts")
        private List<String> relatedAlerts;
    }

    /**
     * Log topic list output
     */
    @Data
    public static class LogTopicsOutput {
        @JsonProperty("success")
        private boolean success;

        @JsonProperty("topics")
        private List<LogTopicInfo> topics;

        @JsonProperty("available_regions")
        private List<String> availableRegions;

        @JsonProperty("default_region")
        private String defaultRegion;

        @JsonProperty("message")
        private String message;
    }
}
