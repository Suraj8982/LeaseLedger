package com.leaseledger.lease;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

/** JpaSpecificationExecutor adds findAll(Specification, Pageable) for the filtered invoice list. */
public interface InvoiceRepository extends JpaRepository<Invoice, Long>, JpaSpecificationExecutor<Invoice> {

    List<Invoice> findByLeaseIdOrderByDueDateAscIdAsc(Long leaseId);

    /** Unpaid invoices due in a date range, with everything a reminder mentions, in one query. */
    @Query("""
            select i from Invoice i
            join fetch i.lease l join fetch l.tenant join fetch l.unit u join fetch u.property
            where i.status = com.leaseledger.lease.InvoiceStatus.PENDING
              and i.dueDate between :from and :to
            order by i.dueDate, i.id
            """)
    List<Invoice> findPendingDueBetween(LocalDate from, LocalDate to);

    /** Lookup and ownership check in one query: only invoices on this manager's leases. */
    Optional<Invoice> findByIdAndLeaseManagerId(Long id, Long managerId);

    /** The same for a tenant: only invoices on their own leases. */
    Optional<Invoice> findByIdAndLeaseTenantId(Long id, Long tenantId);
}
