package com.leaseledger.lease;

import com.leaseledger.notification.NotificationOutbox;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Just after midnight (business time), ends every active lease whose last day was
 * yesterday or earlier, frees its unit and tells the tenant.
 *
 * <p>Like the reminders, it catches up: any lease past its end date is ended, however
 * long ago that was, so a missed night is fixed by the next run.
 */
@Component
public class LeaseExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(LeaseExpiryJob.class);

    private final LeaseRepository leases;
    private final NotificationOutbox outbox;
    private final Clock clock;

    public LeaseExpiryJob(LeaseRepository leases, NotificationOutbox outbox, Clock clock) {
        this.leases = leases;
        this.outbox = outbox;
        this.clock = clock;
    }

    /** @return how many leases were ended */
    @Scheduled(cron = "${leaseledger.jobs.lease-expiry-cron}", zone = "${leaseledger.time-zone}")
    @Transactional
    public int run() {
        LocalDate today = LocalDate.now(clock);
        List<Lease> expired = leases.findActiveEndedBefore(today);
        for (Lease lease : expired) {
            lease.end();
            lease.getUnit().vacate();
        }
        // Same transaction: the leases end and the emails are queued, or neither happens.
        outbox.addAll(expired.stream().map(LeaseNotifications::leaseEnded).toList());
        log.info("Lease expiry: {} leases ended", expired.size());
        return expired.size();
    }
}
