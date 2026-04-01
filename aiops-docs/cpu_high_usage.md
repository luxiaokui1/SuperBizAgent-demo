# High CPU Usage Alert Handling Guide

## Alert Information
- **Alert Name**: `HighCPUUsage`
- **Alert Level**: Critical
- **Trigger Condition**: CPU usage exceeds 80% for 5 consecutive minutes

## Problem Description
When the CPU usage of a server or container continuously exceeds 80%, it may cause:
- Slow application response
- Increased request timeouts
- Excessive system load
- Potential cascade failure (avalanche effect)

## Investigation Steps

### Step 1: Get Current Time
**Tool**: `get_current_time`
**Purpose**: Determine the time range of the alert for subsequent log queries

### Step 2: Query System Logs
**Tool**: `query_logs`
**Parameter Requirements**:
- **Region**: `ap-guangzhou`
- **Log Topic**: `system-metrics`
- **Time Range**: Last 30 minutes
- **Query Condition**: `level:ERROR OR cpu_usage:>80`

**Query Example**:
```
Region: ap-guangzhou
Log Topic: system-metrics
Time Range: 2024-01-20 14:00:00 to 2024-01-20 14:30:00
Query: cpu_usage > 80 AND service_name:*
```

### Step 3: Analyze CPU-Consuming Processes
Review process information in the logs, focusing on:
- Process name and PID
- CPU usage percentage
- Process start time
- Service the process belongs to

### Step 4: Query Application Logs
**Tool**: `query_logs`
**Parameter Requirements**:
- **Region**: `ap-guangzhou`
- **Log Topic**: `application-logs`
- **Time Range**: Matches the alert time
- **Query Condition**: `level:ERROR OR level:WARN`

## Common Root Cause Analysis

### Cause 1: Infinite Loop or Infinite Recursion
**Symptoms**:
- A single process consumes close to 100% CPU
- Large volumes of repeated error stack traces in application logs
- Memory usage may also increase simultaneously

**Resolution**:
1. Immediately restart the affected service instance
2. Review application logs to pinpoint the code issue
3. Roll back to the previous stable version
4. Notify the development team to fix the code bug

### Cause 2: Traffic Spike
**Symptoms**:
- CPU usage rises uniformly across multiple processes
- Noticeable increase in request volume
- Longer response times without obvious errors

**Resolution**:
1. Check for any marketing campaigns or unexpected traffic spikes
2. Trigger the auto-scaling mechanism
3. If the traffic is malicious, enable rate limiting
4. Monitor CPU usage after scaling

### Cause 3: Overlapping Scheduled Tasks
**Symptoms**:
- CPU usage rises periodically
- Occurs at specific time points
- Scheduled task execution records appear in logs

**Resolution**:
1. Review scheduled task configurations
2. Adjust task execution times to avoid overlap
3. Optimize task execution logic
4. Add mutual exclusion locks for task execution

### Cause 4: Slow Database Queries
**Symptoms**:
- High application CPU despite simple business logic
- Slow query records in logs
- High database connection pool utilization

**Resolution**:
1. Query slow SQL logs
2. Optimize SQL statements or add indexes
3. Check for full table scans
4. Consider adding a caching layer

## Emergency Response Measures

### Immediate Actions (within 5 minutes)
1. **Scale Out**: If it is a traffic issue, immediately increase the number of instances
2. **Rate Limit**: If malicious traffic is suspected, enable rate limiting rules
3. **Restart**: If it is a single-instance issue, restart that instance

### Short-Term Measures (within 30 minutes)
1. Analyze logs to identify the root cause
2. If it is a code issue, prepare a rollback
3. If it is a configuration issue, adjust the configuration
4. Continue monitoring CPU usage changes

### Long-Term Optimization
1. Optimize code performance
2. Adjust monitoring alert thresholds
3. Improve auto-scaling policies
4. Conduct regular load testing

## Verification Steps
1. Confirm that CPU usage has dropped to a normal level (<60%)
2. Check that application response times have returned to normal
3. Confirm that no new error logs are being generated
4. Observe for 30 minutes to ensure the issue does not recur

## Related Alerts
- `HighMemoryUsage`: Memory usage too high
- `HighLoadAverage`: System load too high
- `SlowResponse`: Response time too long

## Contact Information
- **Operations Team**: ops-team@company.com
- **Development Team**: dev-team@company.com
- **Emergency Hotline**: 400-xxx-xxxx
