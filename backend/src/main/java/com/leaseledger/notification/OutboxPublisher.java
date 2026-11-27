package com.leaseledger.notification;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Copies outbox rows to the queue every few seconds.
 *
 * <p>Delivery is at least once. If a message reaches SQS but the commit that marks it
 * published fails, it is sent again on the next run. The consumer is built to cope
 * with duplicates (see NotificationDelivery), which is cheaper and more reliable than
 * trying to make this step exactly once.
 */
@Component
@ConditionalOnProperty(name = "leaseledger.notifications.enabled", havingValue = "true")
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final OutboxRepository outbox;
    private final MessageQueue queue;
    private final Clock clock;

    public OutboxPublisher(OutboxRepository outbox, MessageQueue queue, Clock clock) {
        this.outbox = outbox;
        this.queue = queue;
        this.clock = clock;
    }

    /** @return how many messages were sent to the queue */
    @Scheduled(fixedDelayString = "${leaseledger.notifications.publish-interval-ms}")
    @Transactional
    public int publishPending() {
        List<OutboxMessage> batch = outbox.findTop50ByPublishedAtIsNullOrderByIdAsc();
        int sent = 0;
        for (OutboxMessage message : batch) {
            try {
                queue.send(message.getPayload());
            } catch (RuntimeException e) {
                // The queue is probably unreachable, so the rest of the batch would fail too.
                // Stop; the rows stay unpublished and the next run tries again.
                message.recordFailedAttempt();
                log.warn("Could not publish outbox message {} (attempt {}); will retry",
                        message.getDedupKey(), message.getAttempts(), e);
                break;
            }
            message.markPublished(Instant.now(clock));
            sent++;
        }
        return sent;
    }
}
