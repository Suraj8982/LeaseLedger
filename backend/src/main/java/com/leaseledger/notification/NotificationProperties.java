package com.leaseledger.notification;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under "leaseledger.notifications".
 *
 * @param enabled            whether to run the publisher and consumer (they need a queue)
 * @param queueUrl           full SQS queue URL
 * @param from               sender address on emails
 * @param receiveWaitSeconds how long one receive call waits for messages (SQS allows up to 20)
 */
@ConfigurationProperties("leaseledger.notifications")
public record NotificationProperties(boolean enabled, String queueUrl, String from, int receiveWaitSeconds) {
}
