# Milestone 5: rent reminders, lease expiry and the notification queue

Tenants now get emails: before rent is due, while it is overdue, when a lease ends, and when the manager updates a maintenance request. Leases that reach their end date are closed automatically. The interesting part is not sending an email; it is making sure the right email goes out **exactly when the business change happened, once, even when the queue or the mail server misbehaves**.

## What exists after this milestone

There are no new endpoints. Everything here happens in the background.

| What | When | Who is emailed |
|---|---|---|
| Rent due soon | Daily at 09:00 Dubai time, for payments due in the next 3 days | Tenant |
| Rent overdue | Same job, once per week overdue, for up to 8 weeks | Tenant |
| Lease ended | Daily at 00:05, for active leases past their end date; the unit is freed | Tenant |
| Maintenance update | When the manager moves a request to in progress or resolved | Tenant |

## The path of one email

```mermaid
flowchart LR
    subgraph tx[One database transaction]
        change[Business change<br/>e.g. request resolved] --> outbox[(outbox_messages)]
    end
    outbox -->|OutboxPublisher<br/>every few seconds| sqs[[SQS queue]]
    sqs -->|NotificationConsumer<br/>long polling| delivery[NotificationDelivery]
    delivery --> sent[(delivered_notifications)]
    delivery --> smtp[Mail server]
    sqs -.->|after 5 failed receives| dlq[[Dead-letter queue]]
```

## Why not just send the email in the request

The obvious code is: update the request status, then call the mail server. Every way that goes wrong is a real bug:

- **The mail server is slow.** The tenant's or manager's API call now takes as long as SMTP does.
- **The mail server is down.** Either the status change fails because of an email, or the email is silently lost.
- **The transaction rolls back after the email was sent.** The tenant is told "resolved" about a change that never happened.

The fix has two halves: a queue between the API and the email, and an outbox between the database and the queue.

## The transactional outbox

Sending to SQS from inside the request still has the last two problems: SQS can be unreachable, and a message can be sent for a transaction that then rolls back. Those happen because a database commit and a queue send are two separate systems, and there is no transaction that spans both. (This is the **dual-write problem**.)

So the business code never talks to the queue. `NotificationOutbox.add` writes a row into the `outbox_messages` table **in the same transaction** as the business change. The change and its notification are saved together or not at all. That is guaranteed by the database, not by careful coding: the class is annotated `@Transactional(propagation = MANDATORY)`, so calling it outside a transaction throws.

`OutboxPublisher` then reads unpublished rows every few seconds, sends each to SQS and marks it published. If SQS is down, the rows simply wait.

## At-least-once delivery, and why duplicates are expected

Two places can produce a duplicate:

- The publisher sends a message, then crashes before marking it published. The next run sends it again.
- SQS standard queues deliver every message **at least once**, and occasionally twice.

Trying to make each step "exactly once" is expensive and fragile. Instead, the consumer is **idempotent**: `NotificationDelivery` records each notification's `dedup_key` in `delivered_notifications` before sending, in one transaction, and skips any key already recorded. A message delivered twice is emailed once. `NotificationFlowTest.aMessageDeliveredTwiceByTheQueueIsEmailedOnce` checks this.

One gap remains, and it cannot be closed with email: if the email is sent and then the database commit fails, the next attempt sends it again. The mail server is outside our transaction. This window is small and the consequence is one duplicate email, which is acceptable.

## Dedup keys

Every notification has a key that identifies it as a business event: `invoice-17-due-soon`, `invoice-17-overdue-week-2`, `maintenance-5-resolved`, `lease-9-ended`. The same key is used twice:

- **In the outbox** (unique constraint): the reminder job can run any number of times a day and each reminder is queued once.
- **In the consumer**: each reminder is emailed once.

## Retries and the dead-letter queue

The consumer deletes a message from SQS only after it has been handled. If handling fails, it does nothing. SQS hides a received message for the **visibility timeout** (60 seconds here) and then offers it again, so failures are retried without any retry code.

A message that can never succeed (malformed JSON, say) would otherwise retry forever. The queue's **redrive policy** moves a message to a separate dead-letter queue after 5 failed receives, where it can be inspected. Both are queue settings, created by `localstack/create-queues.sh` locally.

## Jobs that catch up

Both scheduled jobs are written as "what should exist by now?" rather than "is today exactly the day?".

- The reminder job looks at a window: anything due in the next 3 days, or overdue by up to 8 weeks. Overdue reminders are keyed by week (days 1 to 7 are week 0, days 8 to 14 week 1). If the server was down on a Tuesday, Wednesday's run sends what was missed.
- The expiry job ends **every** active lease whose end date has passed, however long ago.

Combined with dedup keys, both are safe to run more than once, which matters if two copies of the app are ever running.

## Long polling

`SqsMessageQueue.receive` asks SQS to wait up to 20 seconds for a message rather than return immediately when the queue is empty. SQS charges per request, so polling every second all day would mean about 86,000 mostly empty calls; long polling cuts that to about 4,000 and still delivers new messages as soon as they arrive. The scheduler pool has 4 threads so that a blocked poll does not delay the other jobs.

## Health checks and the mail server

Adding mail configuration made Spring Boot include a mail-server check in `/actuator/health`. A test caught it: with the mail server stopped, the whole application reported 503. On AWS the load balancer reads that endpoint, so a mail outage would have taken the entire API out of service. The mail check is now excluded (`management.health.mail.enabled: false`). Email is not needed to serve requests; while it is down, messages wait in the queue.

## Local development

`docker compose up -d` now also starts:

- **LocalStack with SQS**, and a startup script that creates the queue and its dead-letter queue.
- **Mailpit**, which accepts every email and shows it at http://localhost:8025. Nothing reaches a real inbox.

Notifications are off unless `LEASELEDGER_NOTIFICATIONS_ENABLED=true`. When they are off, notifications still accumulate in the outbox and go out once they are switched on.

The S3 setting `LEASELEDGER_S3_ENDPOINT` became `LEASELEDGER_AWS_ENDPOINT`, because it now applies to every AWS client.

## How it was tested

- `RentReminderRulesTest`: which reminder, if any, an invoice gets on a given day. No Spring, no database.
- `NotificationFlowTest`: the full path with in-memory fakes for SQS and SMTP. Reminders sent once even when the job runs twice; duplicate queue delivery emailed once; mail server down leaves the message queued and it is delivered later; an unreadable message does not block others; leases past their end date are ended and the unit can be leased again.
- `SqsMessageQueueTest`: the real SQS code against LocalStack, started by Testcontainers.
- **A live run.** The packaged app, LocalStack's SQS and Mailpit, all running. A manager updated a maintenance request twice; both emails arrived in Mailpit about 2 seconds later. Then the mail server was stopped and another update made: the delivery failed once, the message stayed in the queue, and about 40 seconds after Mailpit was restarted it was redelivered and emailed exactly once, leaving both queues empty.

## Known limitations

- **The publisher assumes one running copy of the app.** Two copies could both pick up the same unpublished rows and send them twice. The consumer would still email once, but the fix for real scale is `SELECT ... FOR UPDATE SKIP LOCKED`, or a scheduler lock such as ShedLock.
- **The scheduled jobs have the same assumption.** They are safe to run twice, but doing so is wasted work.
- **Published outbox rows are never deleted.** A cleanup job should remove rows older than a few weeks.
- **Only tenants are emailed.** Managers are not told about new maintenance requests or overdue payments.
- **Plain-text emails only**, and no way for a tenant to opt out.
- **Real SQS and real email have not been used.** Everything was run against LocalStack and Mailpit. On AWS, SES offers an SMTP interface, so the same code should work with different settings.
