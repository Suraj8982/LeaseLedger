package com.leaseledger.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.leaseledger.config.AwsConfig;
import com.leaseledger.config.AwsProperties;
import com.leaseledger.notification.MessageQueue.ReceivedMessage;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.localstack.LocalStackContainer;
import org.testcontainers.containers.localstack.LocalStackContainer.Service;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.services.sqs.SqsClient;

/** The real SQS code against a real SQS API (LocalStack in Docker). Skipped without Docker. */
@Testcontainers(disabledWithoutDocker = true)
class SqsMessageQueueTest {

    @Container
    static final LocalStackContainer LOCALSTACK =
            new LocalStackContainer(DockerImageName.parse("localstack/localstack:3.8.1")).withServices(Service.SQS);

    private static SqsClient sqs;
    private static MessageQueue queue;

    @BeforeAll
    static void connect() {
        var aws = new AwsProperties(LOCALSTACK.getRegion(), LOCALSTACK.getEndpointOverride(Service.SQS).toString());
        sqs = new NotificationConfig().sqsClient(aws, AwsConfig.credentialsFor(aws));
        String queueUrl = sqs.createQueue(q -> q.queueName("test-notifications")).queueUrl();
        queue = new SqsMessageQueue(sqs, new NotificationProperties(true, queueUrl, "from@example.com", 1));
    }

    @AfterAll
    static void close() {
        sqs.close();
    }

    @Test
    void sentMessageIsReceivedAndGoneOnceDeleted() {
        queue.send("{\"hello\":\"queue\"}");

        List<ReceivedMessage> received = queue.receive();
        assertThat(received).extracting(ReceivedMessage::body).containsExactly("{\"hello\":\"queue\"}");

        queue.delete(received.get(0));
        assertThat(queue.receive()).isEmpty();
    }
}
