package com.leaseledger.notification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The only way the rest of the app sends a notification.
 *
 * <p>It does not talk to SQS. It writes a row to the outbox table, inside the caller's
 * database transaction. So the notification is saved if and only if the business change
 * is saved: no email about a status change that was rolled back, and no status change
 * whose email was lost because the queue happened to be down. OutboxPublisher moves the
 * rows to SQS afterwards.
 *
 * <p>MANDATORY makes that a rule rather than a convention: calling this outside a
 * transaction throws instead of silently writing on its own.
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class NotificationOutbox {

    private final OutboxRepository outbox;
    private final ObjectMapper json;
    private final Clock clock;

    public NotificationOutbox(OutboxRepository outbox, ObjectMapper json, Clock clock) {
        this.outbox = outbox;
        this.json = json;
        this.clock = clock;
    }

    public void add(Notification notification) {
        addAll(List.of(notification));
    }

    /** @return how many were new. Notifications whose dedup key is already in the outbox are skipped. */
    public int addAll(Collection<Notification> notifications) {
        if (notifications.isEmpty()) {
            return 0;
        }
        Map<String, Notification> byKey = new LinkedHashMap<>();
        notifications.forEach(n -> byKey.putIfAbsent(n.dedupKey(), n));
        Set<String> existing = outbox.findExistingKeys(byKey.keySet());

        Instant now = Instant.now(clock);
        List<OutboxMessage> fresh = byKey.values().stream()
                .filter(n -> !existing.contains(n.dedupKey()))
                .map(n -> new OutboxMessage(n.dedupKey(), toJson(n), now))
                .toList();
        outbox.saveAll(fresh);
        return fresh.size();
    }

    private String toJson(Notification notification) {
        try {
            return json.writeValueAsString(notification);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialise notification " + notification.dedupKey(), e);
        }
    }
}
