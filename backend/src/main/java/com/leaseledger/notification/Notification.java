package com.leaseledger.notification;

/**
 * One message to one person. This is the JSON that travels through the queue.
 *
 * <p>It is rendered (subject and body written out) by the module that knows the
 * business context, so the worker only has to deliver it and needs no access to leases
 * or invoices.
 *
 * @param dedupKey identifies this notification, so it is queued at most once and
 *                 emailed at most once even if the queue delivers it twice
 */
public record Notification(
        String dedupKey,
        NotificationType type,
        String toEmail,
        String toName,
        String subject,
        String body) {
}
