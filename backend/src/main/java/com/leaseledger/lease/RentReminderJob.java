package com.leaseledger.lease;

import com.leaseledger.notification.Notification;
import com.leaseledger.notification.NotificationOutbox;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Once a day, queues reminder emails for unpaid rent.
 *
 * <ul>
 *   <li>Due within the next 3 days (or today): one "due soon" reminder.</li>
 *   <li>Overdue: one reminder per week overdue, for up to 8 weeks.</li>
 * </ul>
 *
 * <p>The rules are written as "should this reminder exist by now?", not "is today
 * exactly the day?". If the job does not run one day (a deploy, an outage), the next
 * run sends whatever was missed instead of skipping it. Dedup keys make running it any
 * number of times safe: a reminder already in the outbox is not added again.
 */
@Component
public class RentReminderJob {

    static final int DUE_SOON_DAYS = 3;
    static final int OVERDUE_WEEKS = 8;

    private static final Logger log = LoggerFactory.getLogger(RentReminderJob.class);

    private final InvoiceRepository invoices;
    private final NotificationOutbox outbox;
    private final Clock clock;

    public RentReminderJob(InvoiceRepository invoices, NotificationOutbox outbox, Clock clock) {
        this.invoices = invoices;
        this.outbox = outbox;
        this.clock = clock;
    }

    /** @return how many new reminders were queued */
    @Scheduled(cron = "${leaseledger.jobs.rent-reminders-cron}", zone = "${leaseledger.time-zone}")
    @Transactional
    public int run() {
        LocalDate today = LocalDate.now(clock);
        List<Notification> reminders = invoices
                .findPendingDueBetween(today.minusWeeks(OVERDUE_WEEKS), today.plusDays(DUE_SOON_DAYS)).stream()
                .map(invoice -> reminderFor(invoice, today))
                .flatMap(Optional::stream)
                .toList();
        int queued = outbox.addAll(reminders);
        log.info("Rent reminders: {} candidates, {} newly queued", reminders.size(), queued);
        return queued;
    }

    static Optional<Notification> reminderFor(Invoice invoice, LocalDate today) {
        if (LeaseNotifications.isDueSoon(invoice.getDueDate(), today)) {
            return Optional.of(LeaseNotifications.rentDueSoon(invoice));
        }
        long daysOverdue = ChronoUnit.DAYS.between(invoice.getDueDate(), today);
        if (daysOverdue >= 1) {
            // Days 1-7 are week 0, days 8-14 week 1, ... Each week gets its own key.
            long week = (daysOverdue - 1) / 7;
            return Optional.of(LeaseNotifications.rentOverdue(invoice, daysOverdue, week));
        }
        return Optional.empty();
    }
}
