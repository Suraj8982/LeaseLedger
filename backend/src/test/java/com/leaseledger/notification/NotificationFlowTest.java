package com.leaseledger.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.leaseledger.lease.LeaseExpiryJob;
import com.leaseledger.lease.RentReminderJob;
import com.leaseledger.support.ApiTestBase;
import com.leaseledger.support.FakeEmailSender;
import com.leaseledger.support.FakeEmailSender.Email;
import com.leaseledger.support.FakeMessageQueue;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The whole path: something happens -> outbox row -> publisher -> queue -> consumer ->
 * email. Uses in-memory fakes for the queue and the mail server; the real SQS code is
 * tested in SqsMessageQueueTest.
 */
class NotificationFlowTest extends ApiTestBase {

    @Autowired
    RentReminderJob reminders;

    @Autowired
    LeaseExpiryJob expiry;

    @Autowired
    OutboxPublisher publisher;

    @Autowired
    NotificationConsumer consumer;

    @Autowired
    FakeMessageQueue queue;

    @Autowired
    FakeEmailSender email;

    @AfterEach
    void mailServerBackUp() {
        email.setFailing(false);
    }

    private void publishAndDeliver() {
        while (publisher.publishPending() > 0) {
            // keep going until the outbox is drained
        }
        consumer.poll();
    }

    private long createLease(Account manager, Account tenant, LocalDate start, int installments) throws Exception {
        return bodyOf(send(post("/api/leases"), manager, Map.of(
                "unitId", createUnit(manager, "5000.00"), "tenantEmail", tenant.email(),
                "startDate", start.toString(), "installments", installments))
                .andExpect(status().isCreated())).get("lease").get("id").asLong();
    }

    private long maintenanceRequest(Account manager, Account tenant) throws Exception {
        long leaseId = createLease(manager, tenant, LocalDate.now(), 12);
        return bodyOf(send(post("/api/maintenance-requests"), tenant, Map.of(
                "leaseId", leaseId, "title", "Leaking tap", "description", "Kitchen tap drips all night."))
                .andExpect(status().isCreated())).get("request").get("id").asLong();
    }

    private void setStatus(Account as, long requestId, String status, String note) throws Exception {
        Map<String, Object> body = note == null ? Map.of("status", status) : Map.of("status", status, "note", note);
        send(post("/api/maintenance-requests/" + requestId + "/status"), as, body).andExpect(status().isOk());
    }

    @Test
    void rentRemindersGoOutOnceEachEvenIfTheJobRunsAgain() throws Exception {
        Account manager = register("MANAGER");
        Account dueSoonTenant = register("TENANT");
        Account lateTenant = register("TENANT");
        // First payment due in 2 days.
        createLease(manager, dueSoonTenant, LocalDate.now().plusDays(2), 12);
        // Monthly from 40 days ago: two payments already overdue, the next one weeks away.
        createLease(manager, lateTenant, LocalDate.now().minusDays(40), 12);

        reminders.run();
        publishAndDeliver();

        List<Email> dueSoon = email.sentTo(dueSoonTenant.email());
        assertThat(dueSoon).hasSize(1);
        assertThat(dueSoon.get(0).subject()).startsWith("AED 5,000.00 due on");
        List<Email> overdue = email.sentTo(lateTenant.email());
        assertThat(overdue).hasSize(2).allSatisfy(e -> assertThat(e.subject()).startsWith("Overdue:"));

        // The job runs again (a second instance, a retry, tomorrow's run within the same week).
        reminders.run();
        publishAndDeliver();

        assertThat(email.sentTo(dueSoonTenant.email())).hasSize(1);
        assertThat(email.sentTo(lateTenant.email())).hasSize(2);
    }

    @Test
    void tenantIsEmailedWhenTheManagerUpdatesTheirRequest() throws Exception {
        Account manager = register("MANAGER");
        Account tenant = register("TENANT");
        long requestId = maintenanceRequest(manager, tenant);

        setStatus(manager, requestId, "IN_PROGRESS", null);
        setStatus(manager, requestId, "RESOLVED", "Replaced the washer.");
        publishAndDeliver();

        List<Email> emails = email.sentTo(tenant.email());
        assertThat(emails).hasSize(2);
        assertThat(emails.get(0).body()).contains("is now being worked on");
        assertThat(emails.get(1).body()).contains("is now resolved").contains("Replaced the washer.");
    }

    @Test
    void tenantIsNotEmailedAboutTheirOwnCancellation() throws Exception {
        Account manager = register("MANAGER");
        Account tenant = register("TENANT");

        setStatus(tenant, maintenanceRequest(manager, tenant), "CANCELLED", null);
        publishAndDeliver();

        assertThat(email.sentTo(tenant.email())).isEmpty();
    }

    @Test
    void aMessageDeliveredTwiceByTheQueueIsEmailedOnce() throws Exception {
        Account manager = register("MANAGER");
        Account tenant = register("TENANT");
        setStatus(manager, maintenanceRequest(manager, tenant), "IN_PROGRESS", null);
        publisher.publishPending();

        // Simulate SQS delivering the same message twice.
        String message = queue.bodies().stream().filter(b -> b.contains(tenant.email())).findFirst().orElseThrow();
        queue.send(message);
        consumer.poll();

        assertThat(email.sentTo(tenant.email())).hasSize(1);
        assertThat(queue.bodies()).doesNotContain(message);
    }

    @Test
    void ifTheMailServerIsDownTheMessageStaysQueuedAndIsRetried() throws Exception {
        Account manager = register("MANAGER");
        Account tenant = register("TENANT");
        setStatus(manager, maintenanceRequest(manager, tenant), "IN_PROGRESS", null);
        publisher.publishPending();

        email.setFailing(true);
        consumer.poll();

        assertThat(email.sentTo(tenant.email())).isEmpty();
        assertThat(queue.bodies()).anyMatch(b -> b.contains(tenant.email()));

        email.setFailing(false);
        consumer.poll();

        assertThat(email.sentTo(tenant.email())).hasSize(1);
        assertThat(queue.bodies()).noneMatch(b -> b.contains(tenant.email()));
    }

    @Test
    void anUnreadableMessageIsLeftForTheDeadLetterQueueAndDoesNotBlockOthers() throws Exception {
        Account manager = register("MANAGER");
        Account tenant = register("TENANT");
        setStatus(manager, maintenanceRequest(manager, tenant), "IN_PROGRESS", null);
        publisher.publishPending();
        String garbage = "this is not a notification";
        queue.send(garbage);

        consumer.poll();

        assertThat(email.sentTo(tenant.email())).hasSize(1);
        assertThat(queue.bodies()).contains(garbage);
        queue.removeBody(garbage);
    }

    @Test
    void leasesPastTheirEndDateAreEndedAndTheUnitFreed() throws Exception {
        Account manager = register("MANAGER");
        Account tenant = register("TENANT");
        // A 12-month lease whose last day was 6 days ago.
        long expiredLease = createLease(manager, tenant, LocalDate.now().minusMonths(12).minusDays(5), 1);
        long currentLease = createLease(manager, register("TENANT"), LocalDate.now(), 12);
        long unitId = bodyOf(send(get("/api/leases/" + expiredLease), manager, null)).get("lease").get("unitId").asLong();

        assertThat(expiry.run()).isGreaterThanOrEqualTo(1);

        send(get("/api/leases/" + expiredLease), manager, null).andExpect(jsonPath("$.lease.status").value("ENDED"));
        send(get("/api/leases/" + currentLease), manager, null).andExpect(jsonPath("$.lease.status").value("ACTIVE"));
        send(post("/api/leases/" + expiredLease + "/terminate"), manager, null).andExpect(status().isConflict());

        // The unit can be leased again.
        send(post("/api/leases"), manager, Map.of("unitId", unitId, "tenantEmail", register("TENANT").email(),
                "startDate", LocalDate.now().toString(), "installments", 12))
                .andExpect(status().isCreated());

        publishAndDeliver();
        assertThat(email.sentTo(tenant.email()))
                .anyMatch(e -> e.subject().startsWith("Your lease for") && e.subject().endsWith("has ended"));

        assertThat(expiry.run()).isZero(); // nothing left to end
    }
}
