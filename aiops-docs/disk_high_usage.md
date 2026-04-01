# High Disk Usage Alert Handling Guide

## Alert Information
- **Alert Name**: `HighDiskUsage`
- **Alert Level**: Warning (>80%) / Critical (>90%)
- **Trigger Condition**: Disk usage exceeds the threshold for 5 consecutive minutes

## Problem Description
High disk usage may cause:
- Inability to write new data
- Log recording failures
- Application crashes
- Database corruption
- Degraded system performance

## Investigation Steps

### Step 1: Get Current Time
**Tool**: `get_current_time`
**Purpose**: Record the alert time for log queries

### Step 2: Query System Disk Usage Logs
**Tool**: `query_logs`
**Parameter Requirements**:
- **Region**: `ap-guangzhou`
- **Log Topic**: `system-metrics`
- **Time Range**: Last 30 minutes
- **Query Condition**: `disk_usage:>80 OR disk_full:true`

**Query Example**:
```
Region: ap-guangzhou
Log Topic: system-metrics
Time Range: [current time - 30 minutes] to [current time]
Query: disk_usage > 80 OR filesystem:full
```

### Step 3: Query Application Logs
**Tool**: `query_logs`
**Parameter Requirements**:
- **Region**: `ap-guangzhou`
- **Log Topic**: `application-logs`
- **Query Condition**: `No space left on device OR disk full`

### Step 4: Analyze Disk Occupancy
Analyze from the logs:
- Which directory occupies the most space
- Log file sizes
- Number of temporary files
- Data file growth trend

## Common Root Cause Analysis

### Cause 1: Oversized Log Files
**Symptoms**:
- The /var/log directory occupies a large amount of space
- Application log files grow continuously
- No log rotation, or log rotation has failed
- Log level set to DEBUG

**Resolution**:
1. **Immediate cleanup**:
   ```bash
   # Find large log files
   find /var/log -type f -size +100M

   # Truncate log files (keep the files)
   > /var/log/application.log

   # Compress old logs
   gzip /var/log/*.log.1

   # Delete old logs
   find /var/log -name "*.log.*" -mtime +7 -delete
   ```

2. **Configure log rotation**:
   - Enable logrotate
   - Set the number of days to retain logs
   - Configure log compression
   - Limit the size of individual log files

3. **Optimize log level**:
   - Use INFO or WARN level in production
   - Avoid logging large objects
   - Reduce unnecessary log entries

### Cause 2: Accumulation of Temporary Files
**Symptoms**:
- The /tmp directory occupies a large amount of space
- Large numbers of temporary files have not been cleaned up
- File upload temp directory is full
- Too many cached files

**Resolution**:
1. **Clean up temporary files**:
   ```bash
   # Find large temporary files
   find /tmp -type f -size +100M

   # Delete temporary files older than 7 days
   find /tmp -type f -mtime +7 -delete

   # Clean up application temp directory
   rm -rf /app/temp/*
   ```

2. **Scheduled cleanup**:
   - Set up a scheduled task to clean up temporary files
   - Clean up old temporary files on application startup
   - Delete files immediately after processing

3. **Optimize temporary file usage**:
   - Use streaming processing to avoid temporary files
   - Limit temporary file sizes
   - Use in-memory caching instead of temporary files

### Cause 3: Data Files Growing Too Fast
**Symptoms**:
- Database files grow continuously
- Business data volume spikes
- No data archiving strategy
- Historical data has not been cleaned up

**Resolution**:
1. **Data cleanup**:
   - Delete expired data
   - Archive historical data
   - Clean up test data
   - Optimize data storage

2. **Data archiving**:
   - Establish a data archiving strategy
   - Archive historical data regularly
   - Use object storage to save archived data
   - Implement hot/cold data separation

3. **Disk expansion**:
   - If it is legitimate business growth, expand the disk
   - Use dynamic cloud disk expansion
   - Consider distributed storage

### Cause 4: Backup Files Taking Up Space
**Symptoms**:
- The backup directory occupies a large amount of space
- Multiple historical backup files exist
- Backup files are not compressed
- Backups have not been transferred to other storage

**Resolution**:
1. **Clean up old backups**:
   ```bash
   # Find backup files
   find /backup -name "*.bak" -mtime +30

   # Delete backups older than 30 days
   find /backup -name "*.bak" -mtime +30 -delete
   ```

2. **Optimize backup strategy**:
   - Keep only the most recent N days of backups
   - Compress backup files
   - Back up to object storage
   - Implement incremental backups

3. **Backup transfer**:
   - Transfer backups to dedicated storage
   - Use cloud storage services
   - Periodically clean up local backups

### Cause 5: Too Many Application Cache Files
**Symptoms**:
- The cache directory occupies a large amount of space
- Cache files are not cleaned up after expiration
- Unreasonable caching strategy
- Low cache hit rate

**Resolution**:
1. **Clear cache**:
   ```bash
   # Clear application cache
   rm -rf /app/cache/*

   # Clear Maven cache
   rm -rf ~/.m2/repository

   # Clear Docker cache
   docker system prune -a
   ```

2. **Optimize caching strategy**:
   - Set cache expiration times
   - Limit cache size
   - Implement LRU eviction
   - Use external cache such as Redis

### Cause 6: Docker Images and Containers
**Symptoms**:
- Docker is occupying a large amount of disk space
- Large numbers of unused images
- Stopped containers have not been cleaned up
- Container logs are too large

**Resolution**:
1. **Clean up Docker resources**:
   ```bash
   # Remove unused images
   docker image prune -a

   # Remove stopped containers
   docker container prune

   # Remove unused volumes
   docker volume prune

   # Remove all unused resources
   docker system prune -a --volumes
   ```

2. **Limit container logs**:
   - Configure logging driver
   - Limit log file size
   - Set up log rotation

3. **Optimize images**:
   - Use multi-stage builds
   - Reduce image size
   - Regularly clean up old images

## Emergency Response Measures

### Immediate Actions (within 5 minutes)
1. **Quick cleanup**:
   - Delete large log files
   - Clean up temporary files
   - Delete unnecessary files

2. **Free up space**:
   ```bash
   # Find the 10 largest files
   du -ah / | sort -rh | head -n 10

   # Find the 10 largest directories
   du -h --max-depth=1 / | sort -rh | head -n 10
   ```

3. **Emergency expansion**:
   - If quick cleanup is not possible, immediately expand the disk

### Short-Term Measures (within 30 minutes)
1. **System cleanup**:
   - Clear package manager cache
   - Clean up system logs
   - Clean up core dump files

2. **Application optimization**:
   - Configure log rotation
   - Clear application cache
   - Delete expired data

3. **Monitoring setup**:
   - Set disk usage alerts
   - Monitor disk growth trends
   - Regularly check for large files

### Long-Term Optimization
1. **Automated cleanup**:
   - Set up scheduled cleanup tasks
   - Implement automatic log rotation
   - Automatically archive historical data

2. **Capacity planning**:
   - Plan capacity based on business growth trends
   - Reserve sufficient disk space
   - Implement elastic expansion

3. **Improve monitoring**:
   - Monitor disk usage for each directory
   - Predict disk usage trends
   - Alert in advance

## Commonly Used Commands

### View Disk Usage
```bash
# View disk usage rate
df -h

# View directory size
du -sh /var/log

# Find large files
find / -type f -size +1G

# View inode usage
df -i
```

### Cleanup Commands
```bash
# Truncate file contents (keep the file)
> /var/log/large.log

# Delete files older than N days
find /path -mtime +N -delete

# Compress log files
gzip /var/log/*.log

# Clean package manager cache
yum clean all  # CentOS
apt-get clean  # Ubuntu
```

## Verification Steps
1. Confirm that disk usage has dropped to a safe level (<70%)
2. Check that the application is running normally
3. Verify that logs can be written normally
4. Confirm that the database is running normally
5. Continue monitoring disk usage

## Preventive Measures
1. **Monitoring alerts**: Set 60% warning, 80% critical alerts
2. **Regular cleanup**: Automatically clean up temporary files and old logs weekly
3. **Capacity planning**: Expand capacity in advance based on growth trends
4. **Log management**: Implement a unified log management strategy
5. **Data archiving**: Establish data archiving and cleanup mechanisms

## Related Alerts
- `InodeFull`: Inodes exhausted
- `DiskIOHigh`: Disk I/O too high
- `DiskReadOnly`: Disk is read-only
- `FileSystemError`: File system error

## Contact Information
- **Operations Team**: ops-team@company.com
- **Storage Team**: storage-team@company.com
- **Emergency Hotline**: 400-xxx-xxxx

## Reference Documents
- [Disk Management Best Practices](internal-docs/disk-management.md)
- [Log Management Standards](internal-docs/log-management.md)
- [Data Archiving Strategy](internal-docs/data-archiving.md)
