package com.leaseledger.lease;

import com.leaseledger.notification.Notification;
import com.leaseledger.notification.NotificationType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * The wording of lease and rent emails. Kept in the lease module, which knows what an
 * invoice is; the notification module only delivers the finished text.
 */
final class LeaseNotifications {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

    private LeaseNotifications() {
    }

    static Notification rentDueSoon(Invoice invoice) {
        Lease lease = invoice.getLease();
        String body = greeting(lease)
                + "This is a reminder that " + describe(invoice) + " of " + aed(invoice.getAmount())
                + " for " + unit(lease) + " is due on " + DATE.format(invoice.getDueDate()) + ".\n\n"
                + "If you have already paid, you can ignore this message.\n\n"
                + "LeaseLedger";
        return new Notification(
                "invoice-" + invoice.getId() + "-due-soon",
                NotificationType.RENT_DUE_SOON,
                lease.getTenant().getEmail(),
                lease.getTenant().getFullName(),
                aed(invoice.getAmount()) + " due on " + DATE.format(invoice.getDueDate()),
                body);
    }

    /**
     * @param week which weekly reminder this is: 0 for the first week overdue, 1 for the
     *             second, and so on. Part of the dedup key, so each week sends once.
     */
    static Notification rentOverdue(Invoice invoice, long daysOverdue, long week) {
        Lease lease = invoice.getLease();
        String body = greeting(lease)
                + capitalise(describe(invoice)) + " of " + aed(invoice.getAmount()) + " for " + unit(lease)
                + " was due on " + DATE.format(invoice.getDueDate()) + " and is now "
                + daysOverdue + (daysOverdue == 1 ? " day" : " days") + " overdue.\n\n"
                + "Please pay as soon as you can, or contact your property manager if there is a problem.\n\n"
                + "LeaseLedger";
        return new Notification(
                "invoice-" + invoice.getId() + "-overdue-week-" + week,
                NotificationType.RENT_OVERDUE,
                lease.getTenant().getEmail(),
                lease.getTenant().getFullName(),
                "Overdue: " + aed(invoice.getAmount()) + " was due on " + DATE.format(invoice.getDueDate()),
                body);
    }

    static Notification leaseEnded(Lease lease) {
        String body = greeting(lease)
                + "Your lease for " + unit(lease) + " ended on " + DATE.format(lease.getEndDate()) + ".\n\n"
                + "Any payments still outstanding remain due. Please contact your property manager "
                + "about your security deposit and moving out.\n\n"
                + "LeaseLedger";
        return new Notification(
                "lease-" + lease.getId() + "-ended",
                NotificationType.LEASE_ENDED,
                lease.getTenant().getEmail(),
                lease.getTenant().getFullName(),
                "Your lease for " + unit(lease) + " has ended",
                body);
    }

    private static String greeting(Lease lease) {
        return "Hi " + lease.getTenant().getFullName() + ",\n\n";
    }

    private static String describe(Invoice invoice) {
        return invoice.getType() == InvoiceType.DEPOSIT
                ? "your security deposit"
                : "rent payment " + invoice.getSequenceNo() + " of " + invoice.getLease().getInstallments();
    }

    private static String unit(Lease lease) {
        return "unit " + lease.getUnit().getUnitNumber() + ", " + lease.getUnit().getProperty().getName();
    }

    static String aed(BigDecimal amount) {
        return String.format(Locale.ENGLISH, "AED %,.2f", amount);
    }

    private static String capitalise(String text) {
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    static boolean isDueSoon(LocalDate dueDate, LocalDate today) {
        return !dueDate.isBefore(today) && !dueDate.isAfter(today.plusDays(RentReminderJob.DUE_SOON_DAYS));
    }
}
