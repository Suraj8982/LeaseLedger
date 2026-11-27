package com.leaseledger.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on @Scheduled methods (reminders, lease expiry, outbox publisher, queue consumer).
 * Tests switch this off with leaseledger.jobs.enabled=false and call the jobs directly,
 * so nothing runs at an unpredictable moment in the middle of a test.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "leaseledger.jobs.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
