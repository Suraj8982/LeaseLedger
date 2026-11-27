package com.leaseledger.notification;

import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sends one notification, at most once per dedup key.
 *
 * <p>An idempotent consumer: SQS standard queues deliver every message at least once,
 * occasionally twice, and the outbox publisher can also resend. So "have I already sent
 * this?" is checked here, against the database, before sending.
 */
@Service
public class NotificationDelivery {

    private final DeliveredNotificationRepository delivered;
    private final EmailSender email;
    private final Clock clock;

    public NotificationDelivery(DeliveredNotificationRepository delivered, EmailSender email, Clock clock) {
        this.delivered = delivered;
        this.email = email;
        this.clock = clock;
    }

    /** @return false if it had already been sent, so nothing was done */
    @Transactional
    public boolean deliver(Notification notification) {
        if (delivered.existsById(notification.dedupKey())) {
            return false;
        }
        // Record first, then send, in one transaction. If sending fails, the record is
        // rolled back and the message is retried. The remaining gap: the email goes out
        // and then the commit fails, giving one duplicate. With email that cannot be
        // closed completely, because the mail server is outside our transaction.
        delivered.saveAndFlush(new DeliveredNotification(notification.dedupKey(), Instant.now(clock)));
        email.send(notification.toEmail(), notification.subject(), notification.body());
        return true;
    }
}
