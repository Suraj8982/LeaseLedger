package com.leaseledger.support;

import com.leaseledger.notification.MessageQueue;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Primary;

/**
 * In-memory stand-in for SQS. A received message stays in the queue until deleted,
 * and every receive returns all of them, as if the visibility timeout had already run
 * out. That makes "not deleted, so it comes back" easy to test.
 */
@Primary
public class FakeMessageQueue implements MessageQueue {

    private final Map<String, String> messages = new LinkedHashMap<>();

    @Override
    public synchronized void send(String body) {
        messages.put(UUID.randomUUID().toString(), body);
    }

    @Override
    public synchronized List<ReceivedMessage> receive() {
        List<ReceivedMessage> all = new ArrayList<>();
        messages.forEach((handle, body) -> all.add(new ReceivedMessage(body, handle)));
        return all;
    }

    @Override
    public synchronized void delete(ReceivedMessage message) {
        messages.remove(message.receiptHandle());
    }

    public synchronized List<String> bodies() {
        return new ArrayList<>(messages.values());
    }

    public synchronized void removeBody(String body) {
        messages.values().removeIf(body::equals);
    }
}
