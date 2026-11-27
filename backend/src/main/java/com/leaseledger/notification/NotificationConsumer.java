package com.leaseledger.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.leaseledger.notification.MessageQueue.ReceivedMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The worker: takes notifications off the queue and emails them.
 *
 * <p>A message is deleted from the queue only after it was handled. If anything fails,
 * it is left alone: SQS makes it visible again after the visibility timeout and it is
 * retried. After several failed attempts SQS moves it to a dead-letter queue, so one
 * broken message cannot block or loop forever. Those retry rules are queue settings,
 * not code here.
 *
 * <p>This runs inside the same application as the API, but it shares nothing with the
 * request path except the database. Started with only notifications enabled, the same
 * jar can run as a separate worker process.
 */
@Component
@ConditionalOnProperty(name = "leaseledger.notifications.enabled", havingValue = "true")
public class NotificationConsumer {

    private static final Logger log = LoggerFactory.getLogger(NotificationConsumer.class);

    private final MessageQueue queue;
    private final NotificationDelivery delivery;
    private final ObjectMapper json;

    public NotificationConsumer(MessageQueue queue, NotificationDelivery delivery, ObjectMapper json) {
        this.queue = queue;
        this.delivery = delivery;
        this.json = json;
    }

    /** @return how many messages were handled and removed from the queue */
    @Scheduled(fixedDelay = 1000)
    public int poll() {
        int handled = 0;
        for (ReceivedMessage message : queue.receive()) {
            try {
                Notification notification = json.readValue(message.body(), Notification.class);
                delivery.deliver(notification);
                queue.delete(message);
                handled++;
            } catch (Exception e) {
                log.warn("Notification not delivered; the queue will offer it again", e);
            }
        }
        return handled;
    }
}
