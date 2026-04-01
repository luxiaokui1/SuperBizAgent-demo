# Service Unavailable Alert Handling Guide

## Alert Information
- **Alert Name**: `ServiceUnavailable`
- **Alert Level**: Emergency
- **Trigger Condition**: Service health check fails or error rate exceeds 50%

## Problem Description
Service unavailability is the most severe type of failure and may cause:
- Users unable to access the service
- Complete business interruption
- Potential financial losses
- Damage to company reputation

## Investigation Steps

### Step 1: Get Current Time
**Tool**: `get_current_time`
**Purpose**: Record the time of the failure for subsequent analysis

### Step 2: Query Service Status Logs
**Tool**: `query_logs`
**Parameter Requirements**:
- **Region**: `ap-guangzhou`
- **Log Topic**: `application-logs`
- **Time Range**: Last 15 minutes
- **Query Condition**: `level:ERROR OR level:FATAL OR status:500`

**Query Example**:
```
Region: ap-guangzhou
Log Topic: application-logs
Time Range: [current time - 15 minutes] to [current time]
Query: (level:ERROR OR level:FATAL) AND service_name:*
```

### Step 3: Query System Event Logs
**Tool**: `query_logs`
**Parameter Requirements**:
- **Region**: `ap-guangzhou`
- **Log Topic**: `system-events`
- **Query Condition**: `event:restart OR event:crash OR event:oom_kill`

### Step 4: Check Dependency Service Status
**Tool**: `query_logs`
**Parameter Requirements**:
- **Region**: `ap-guangzhou`
- **Log Topic**: `application-logs`
- **Query Condition**: `downstream_service OR database OR redis OR mq`

## Common Root Cause Analysis

### Cause 1: Application Crash or Failure to Start
**Symptoms**:
- All instances are unable to respond
- Startup failure records in logs
- Possible OOM or other fatal errors
- All health checks failing

**Resolution**:
1. **Immediate rollback**:
   - If the issue appeared after a new version deployment, immediately roll back to the previous stable version
   - Use blue-green deployment or canary release strategies

2. **Emergency fix**:
   - Check startup logs to locate the issue
   - Verify that configuration files are correct
   - Confirm that dependency services are available
   - Redeploy after fixing

3. **Temporary measures**:
   - Enable backup service
   - Display a maintenance page
   - Notify users of the service anomaly

### Cause 2: Database Connection Failure
**Symptoms**:
- Database connection errors in logs
- "Connection refused" or "Too many connections"
- Database service anomaly
- Connection pool exhausted

**Resolution**:
1. **Check database status**:
   - Confirm whether the database service is running
   - Check the number of database connections
   - Review database error logs

2. **Restore database connections**:
   - Restart the database (if necessary)
   - Increase the maximum number of connections
   - Release zombie connections
   - Check network connectivity

3. **Application-layer handling**:
   - Restart the application to rebuild the connection pool
   - Adjust connection pool configuration
   - Implement a connection retry mechanism

### Cause 3: Dependency Service Failure
**Symptoms**:
- Third-party service call failures in logs
- Middleware such as Redis or MQ unavailable
- Network connection timeouts
- Cascading failures

**Resolution**:
1. **Quick degradation**:
   - Enable circuit breaker mechanism
   - Skip non-critical dependencies
   - Use cached data
   - Return degraded responses

2. **Restore dependency services**:
   - Check the status of services such as Redis and MQ
   - Restart the failing dependency services
   - Fix network connectivity issues

3. **Isolate the failure**:
   - Prevent the failure from spreading
   - Limit the number of retries
   - Implement timeout control

### Cause 4: Configuration Error
**Symptoms**:
- Recent configuration changes were made
- Configuration loading errors in logs
- Specific environment variables missing
- Startup parameters incorrect

**Resolution**:
1. **Roll back configuration**:
   - Restore the previous correct configuration
   - Check configuration file syntax
   - Verify environment variables

2. **Fix configuration**:
   - Compare with the correct configuration file
   - Correct the erroneous configuration items
   - Reload the configuration

3. **Configuration management**:
   - Use a configuration center for unified management
   - Require approval for configuration changes
   - Retain configuration version history

### Cause 5: Resource Exhaustion
**Symptoms**:
- Disk space full
- File descriptors exhausted
- Port in use
- OOM due to insufficient memory

**Resolution**:
1. **Clean up resources**:
   - Free up disk space (logs, temporary files)
   - Release file descriptors
   - Kill the process occupying the port

2. **Expand resources**:
   - Increase disk space
   - Adjust system limits (ulimit)
   - Increase memory configuration

3. **Optimize usage**:
   - Implement log rotation
   - Close file handles promptly
   - Optimize memory usage

### Cause 6: Network Failure
**Symptoms**:
- Unable to access the service
- Network connection timeouts
- Load balancer anomaly
- DNS resolution failure

**Resolution**:
1. **Check network**:
   - Test network connectivity (ping, telnet)
   - Check firewall rules
   - Verify security group configuration
   - Check DNS resolution

2. **Fix network**:
   - Restart network services
   - Correct routing configuration
   - Update load balancer configuration
   - Switch to backup network

3. **Traffic switching**:
   - Switch to a backup region
   - Use backup domain name
   - Enable CDN

## Emergency Response Process

### First Response (within 1 minute)
1. **Confirm failure**: Confirm the service is truly unavailable via monitoring and logs
2. **Initiate emergency**: Notify relevant personnel and start the emergency response process
3. **Damage control**:
   - If only some instances have failed, remove the failed instances
   - If all instances have failed, enable backup service or maintenance page

### Within 5 Minutes
1. **Quick diagnosis**: Review logs and monitoring to quickly identify the root cause
2. **Decision making**:
   - If it can be fixed quickly, fix it immediately
   - If it cannot be fixed quickly, execute a rollback
   - If it is a dependency failure, enable degradation

### Within 15 Minutes
1. **Restore service**: Restore service through rollback, fix, or degradation
2. **Verify functionality**: Confirm that core functionality is available
3. **Monitor and observe**: Continue monitoring service status

### Within 30 Minutes
1. **Comprehensive verification**: Verify that all features are working normally
2. **Notify users**: If users are affected, publish an announcement
3. **Initial summary**: Record the cause of the failure and the handling process

## Verification Steps
1. **Health check**: Confirm that health checks pass for all instances
2. **Functional test**: Test core business functionality
3. **Performance verification**: Confirm that response time and throughput are normal
4. **Error rate**: Confirm that the error rate has dropped to a normal level (<1%)
5. **Continuous monitoring**: Observe for 30 minutes to ensure stability

## Preventive Measures
1. **High-availability architecture**:
   - Multi-instance deployment
   - Multi-region disaster recovery
   - Database primary-replica replication
   - Critical service redundancy

2. **Monitoring and alerts**:
   - Comprehensive health checks
   - Real-time monitoring alerts
   - Automatic failover
   - Automatic anomaly recovery

3. **Release strategy**:
   - Gradual rollout
   - Blue-green deployment
   - Canary release
   - Quick rollback mechanism

4. **Fault-tolerant design**:
   - Circuit breaker and degradation
   - Rate limiting protection
   - Timeout control
   - Retry mechanism

5. **Drills and testing**:
   - Regular failure drills
   - Load testing
   - Chaos engineering
   - Emergency plan drills

## Post-Incident Review
After service recovery, a post-incident review is mandatory:

1. **Failure timeline**: Record the complete timeline of the failure: occurrence, discovery, handling, and recovery
2. **Root cause analysis**: Thoroughly analyze the root cause of the failure
3. **Impact assessment**: Assess the scope and losses caused by the failure
4. **Improvement measures**: Formulate measures to prevent similar failures
5. **Document updates**: Update operations documentation and emergency plans

## Related Alerts
- `HighErrorRate`: Error rate too high
- `HealthCheckFailed`: Health check failed
- `AllInstancesDown`: All instances offline
- `DatabaseConnectionFailed`: Database connection failed

## Emergency Contact Information
- **Operations On-call**: 400-xxx-1111 (24 hours)
- **Development On-call**: 400-xxx-2222 (24 hours)
- **DBA On-call**: 400-xxx-3333 (24 hours)
- **Network Team**: 400-xxx-4444
- **Security Team**: 400-xxx-5555

## Escalation Policy
- **Not resolved within 15 minutes**: Escalate to Technical Director
- **Not resolved within 30 minutes**: Escalate to CTO
- **Not resolved within 1 hour**: Initiate highest-level emergency response

## Reference Documents
- [Emergency Response Process](internal-docs/emergency-response.md)
- [Incident Handling Manual](internal-docs/incident-handbook.md)
- [High-Availability Architecture Design](internal-docs/ha-architecture.md)
