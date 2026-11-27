package com.leaseledger.notification;

import java.util.List;

/**
 * What the notification code needs from a message queue. Production uses
 * {@link SqsMessageQueue}; tests use an in-memory fake.
 */
public interface MessageQueue {

    /** A message taken from the queue. It stays in the queue, hidden, until it is deleted. */
    record ReceivedMessage(String body, String receiptHandle) {
    }

    void send(String body);

    /** Waits briefly for messages and returns up to a small batch. May return none. */
    List<ReceivedMessage> receive();

    /** Confirms a message was handled, so the queue never delivers it again. */
    void delete(ReceivedMessage message);
}
