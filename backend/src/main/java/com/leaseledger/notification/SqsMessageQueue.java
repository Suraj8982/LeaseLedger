package com.leaseledger.notification;

import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;

@Component
@ConditionalOnProperty(name = "leaseledger.notifications.enabled", havingValue = "true")
public class SqsMessageQueue implements MessageQueue {

    /** The most SQS returns in one receive call. */
    private static final int MAX_BATCH = 10;

    private final SqsClient sqs;
    private final String queueUrl;
    private final int waitSeconds;

    public SqsMessageQueue(SqsClient sqs, NotificationProperties properties) {
        if (properties.queueUrl() == null || properties.queueUrl().isBlank()) {
            throw new IllegalStateException(
                    "Notifications are enabled but LEASELEDGER_SQS_QUEUE_URL is not set");
        }
        this.sqs = sqs;
        this.queueUrl = properties.queueUrl();
        this.waitSeconds = properties.receiveWaitSeconds();
    }

    @Override
    public void send(String body) {
        sqs.sendMessage(m -> m.queueUrl(queueUrl).messageBody(body));
    }

    @Override
    public List<ReceivedMessage> receive() {
        // Long polling: SQS holds the request open until a message arrives or the wait
        // runs out. Far fewer empty calls than asking every second (SQS bills per call).
        return sqs.receiveMessage(r -> r.queueUrl(queueUrl).maxNumberOfMessages(MAX_BATCH).waitTimeSeconds(waitSeconds))
                .messages().stream()
                .map(m -> new ReceivedMessage(m.body(), m.receiptHandle()))
                .toList();
    }

    @Override
    public void delete(ReceivedMessage message) {
        sqs.deleteMessage(d -> d.queueUrl(queueUrl).receiptHandle(message.receiptHandle()));
    }
}
