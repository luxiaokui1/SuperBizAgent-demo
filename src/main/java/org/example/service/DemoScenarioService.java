package org.example.service;

import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class DemoScenarioService {

    public record DemoScenario(
        String id,
        String title,
        String summary,
        List<String> metrics,
        List<String> logs,
        List<String> runbookNotes,
        List<String> actions,
        String report
    ) {}

    public Map<String, DemoScenario> getScenarios() {
        Map<String, DemoScenario> scenarios = new LinkedHashMap<>();
        scenarios.put("cpu-high", buildCpuHigh());
        scenarios.put("memory-leak", buildMemoryLeak());
        scenarios.put("service-unavailable", buildServiceUnavailable());
        scenarios.put("slow-response", buildSlowResponse());
        return scenarios;
    }

    public DemoScenario getScenario(String id) {
        return getScenarios().getOrDefault(id, buildServiceUnavailable());
    }

    private DemoScenario buildCpuHigh() {
        String report = """
            # CPU High Usage Demo

            ## Alert Summary
            - Service: `checkout-service`
            - Severity: `P2`
            - Time window: last 15 minutes
            - Trigger: CPU usage above 92 percent on 3 of 4 pods

            ## Evidence Collected
            - Prometheus shows sustained CPU saturation after a traffic spike.
            - Error rate is only slightly elevated, so this is likely a performance bottleneck rather than a full outage.
            - Logs show repeated warnings about expensive JSON serialization on the `/checkout/preview` endpoint.
            - The runbook notes that this service often regresses after enabling verbose pricing recalculation.

            ## Root Cause Hypothesis
            The most likely cause is a CPU-heavy request path introduced by the latest checkout preview logic. The service is still available, but it is operating close to saturation and may degrade further under load.

            ## Recommended Actions
            1. Temporarily scale the deployment from 4 to 6 pods.
            2. Disable the expensive preview recalculation flag if available.
            3. Review the latest deployment diff around JSON serialization and pricing logic.
            4. Monitor CPU, p95 latency, and error rate for the next 30 minutes.

            ## Ticket Summary
            `[P2] checkout-service high CPU usage with performance degradation`
            """;

        return new DemoScenario(
            "cpu-high",
            "CPU High Usage",
            "Traffic growth pushed checkout pods into sustained CPU saturation.",
            List.of(
                "CPU usage: 92% to 97% on 3/4 pods",
                "P95 latency: 480ms to 920ms",
                "Error rate: 0.6% to 2.1%"
            ),
            List.of(
                "WARN expensive serialization detected for /checkout/preview",
                "INFO autoscaler pending due to replica quota"
            ),
            List.of(
                "Runbook recommends checking recent pricing logic changes",
                "Scale out first if service remains available"
            ),
            List.of(
                "Scale deployment temporarily",
                "Disable the preview flag if needed",
                "Review latest release diff"
            ),
            report
        );
    }

    private DemoScenario buildMemoryLeak() {
        String report = """
            # Memory Leak Demo

            ## Alert Summary
            - Service: `notification-worker`
            - Severity: `P2`
            - Time window: last 45 minutes
            - Trigger: heap usage steadily increased from 58 percent to 94 percent

            ## Evidence Collected
            - Memory metrics show monotonic growth instead of periodic garbage collection recovery.
            - Restarted pods recover temporarily, then memory rises again.
            - Logs show repeated attachment-processing events with unusually large payloads.
            - The internal runbook links this pattern to unbounded in-memory buffering in worker batch mode.

            ## Root Cause Hypothesis
            This looks like a memory retention issue in attachment batching. The service is not fully down yet, but it is likely to hit OOM if traffic continues at the current level.

            ## Recommended Actions
            1. Restart the hottest pod to reduce immediate risk.
            2. Reduce batch size for attachment processing.
            3. Add heap dump capture if the issue reproduces in staging.
            4. Investigate recent changes to batch buffering logic.

            ## Ticket Summary
            `[P2] notification-worker memory growth indicates possible leak`
            """;

        return new DemoScenario(
            "memory-leak",
            "Memory Leak / OOM Risk",
            "Worker pods show monotonic heap growth with repeated large attachment batches.",
            List.of(
                "Heap usage: 58% to 94%",
                "GC pause time: up 35%",
                "Restart count: 2 in 1 hour"
            ),
            List.of(
                "WARN attachment batch exceeded expected payload size",
                "INFO worker recovered briefly after restart"
            ),
            List.of(
                "Runbook flags monotonic heap growth as likely retention issue",
                "Smaller batch size is the recommended first mitigation"
            ),
            List.of(
                "Restart the hottest pod",
                "Reduce attachment batch size",
                "Capture heap dump in non-prod"
            ),
            report
        );
    }

    private DemoScenario buildServiceUnavailable() {
        String report = """
            # Service Unavailable Demo

            ## Alert Summary
            - Service: `payment-service`
            - Severity: `P1`
            - Time window: last 10 minutes
            - Trigger: 5xx error rate increased sharply and checkout failures are affecting customers

            ## Evidence Collected
            - Error rate increased from 1 percent to 18 percent.
            - P95 latency spiked at the same time as database connection usage exceeded 95 percent.
            - Logs show repeated `connection timeout` messages from the payment persistence layer.
            - The internal runbook lists connection pool exhaustion as a common root cause for this exact symptom set.

            ## Root Cause Hypothesis
            The strongest hypothesis is database connection pool exhaustion. Requests are timing out while waiting for connections, which leads to high latency and a visible 5xx spike.

            ## Recommended Actions
            1. Check slow queries and connection leaks in the payment database layer.
            2. Increase application replicas or connection pool limits as a short-term mitigation.
            3. Roll back the latest deployment if the issue started right after release.
            4. Watch error rate and latency after mitigation to confirm recovery.

            ## Ticket Summary
            `[P1] payment-service 5xx spike likely caused by DB connection saturation`
            """;

        return new DemoScenario(
            "service-unavailable",
            "Service Unavailable",
            "Payment requests are failing with 5xx spikes and connection timeouts.",
            List.of(
                "5xx error rate: 1% to 18%",
                "P95 latency: 240ms to 2.8s",
                "DB connection usage: 96%"
            ),
            List.of(
                "ERROR connection timeout in PaymentRepository",
                "WARN retries exhausted for createPayment request"
            ),
            List.of(
                "Runbook maps this signature to connection pool exhaustion",
                "Rollback is suggested if issue correlates with release"
            ),
            List.of(
                "Inspect slow queries and connection leaks",
                "Scale replicas or adjust pool size",
                "Rollback latest release if needed"
            ),
            report
        );
    }

    private DemoScenario buildSlowResponse() {
        String report = """
            # Slow Response Demo

            ## Alert Summary
            - Service: `order-service`
            - Severity: `P2`
            - Time window: last 20 minutes
            - Trigger: latency threshold breached for order creation endpoint

            ## Evidence Collected
            - P95 latency increased from 320ms to 1.6s.
            - CPU and memory remain normal, so compute saturation is unlikely.
            - Logs show repeated downstream timeout warnings for inventory checks.
            - The runbook recommends checking dependency health when application resources are normal but latency spikes.

            ## Root Cause Hypothesis
            The most likely cause is a slow downstream dependency, specifically the inventory check path. The service is still serving traffic, but degraded dependency performance is increasing end-to-end response time.

            ## Recommended Actions
            1. Check inventory-service latency and timeout configuration.
            2. Reduce synchronous dependency calls if cached inventory is acceptable.
            3. Raise timeout alerts on the downstream service to catch recurrence earlier.
            4. Monitor order throughput and abandonment rate during remediation.

            ## Ticket Summary
            `[P2] order-service slow response likely caused by inventory dependency latency`
            """;

        return new DemoScenario(
            "slow-response",
            "Slow Response",
            "Order creation is degraded by a slow downstream inventory dependency.",
            List.of(
                "P95 latency: 320ms to 1.6s",
                "CPU usage: stable at 41%",
                "Memory usage: stable at 54%"
            ),
            List.of(
                "WARN inventory check timed out after 1200ms",
                "INFO fallback cache miss for SKU availability"
            ),
            List.of(
                "Runbook recommends downstream health verification",
                "Dependency latency is favored over app saturation"
            ),
            List.of(
                "Inspect inventory-service latency",
                "Use cached inventory where acceptable",
                "Add tighter downstream alerting"
            ),
            report
        );
    }
}
