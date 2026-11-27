package com.leaseledger.lease;

import static org.assertj.core.api.Assertions.assertThat;

import com.leaseledger.notification.Notification;
import com.leaseledger.notification.NotificationType;
import com.leaseledger.property.Property;
import com.leaseledger.property.Unit;
import com.leaseledger.property.UnitStatus;
import com.leaseledger.user.Role;
import com.leaseledger.user.User;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The reminder rules on their own: which reminder, if any, an invoice gets on a given day. */
class RentReminderRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 3, 10);

    private static Invoice invoiceDue(LocalDate dueDate) {
        Unit unit = new Unit(new Property(1L, "Marina Heights", "12 Al Wasl Road", "Dubai"),
                "101", 2, new BigDecimal("8500.00"), UnitStatus.OCCUPIED);
        User tenant = new User("tenant@example.com", "hash", "Aisha Khan", Role.TENANT);
        Lease lease = new Lease(unit, tenant, 1L, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31),
                new BigDecimal("102000.00"), 4, BigDecimal.ZERO);
        return new Invoice(lease, InvoiceType.RENT, 2, dueDate, new BigDecimal("25500.00"));
    }

    private static Optional<Notification> reminderOn(LocalDate dueDate) {
        return RentReminderJob.reminderFor(invoiceDue(dueDate), TODAY);
    }

    @ParameterizedTest(name = "due in {0} days")
    @CsvSource({"0", "1", "3"})
    void dueWithinThreeDaysGetsADueSoonReminder(int daysAhead) {
        Notification reminder = reminderOn(TODAY.plusDays(daysAhead)).orElseThrow();

        assertThat(reminder.type()).isEqualTo(NotificationType.RENT_DUE_SOON);
        assertThat(reminder.dedupKey()).endsWith("-due-soon");
    }

    @Test
    void dueFurtherAheadGetsNothingYet() {
        assertThat(reminderOn(TODAY.plusDays(4))).isEmpty();
    }

    @ParameterizedTest(name = "{0} days overdue -> week {1}")
    @CsvSource({"1, 0", "7, 0", "8, 1", "14, 1", "15, 2", "56, 7"})
    void overdueGetsOneReminderPerWeek(int daysOverdue, int week) {
        Notification reminder = reminderOn(TODAY.minusDays(daysOverdue)).orElseThrow();

        assertThat(reminder.type()).isEqualTo(NotificationType.RENT_OVERDUE);
        assertThat(reminder.dedupKey()).endsWith("-overdue-week-" + week);
        assertThat(reminder.body()).contains(daysOverdue + (daysOverdue == 1 ? " day overdue" : " days overdue"));
    }

    @Test
    void emailNamesTheTenantAmountUnitAndDate() {
        Notification reminder = reminderOn(TODAY.plusDays(2)).orElseThrow();

        assertThat(reminder.toEmail()).isEqualTo("tenant@example.com");
        assertThat(reminder.subject()).isEqualTo("AED 25,500.00 due on 12 March 2027");
        assertThat(reminder.body())
                .startsWith("Hi Aisha Khan,")
                .contains("rent payment 2 of 4")
                .contains("unit 101, Marina Heights");
    }
}
