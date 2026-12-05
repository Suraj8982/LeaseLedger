package com.leaseledger.payment;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    List<Payment> findByInvoiceIdOrderByIdDesc(Long invoiceId);

    long countByInvoiceId(Long invoiceId);

    Optional<Payment> findByProviderSessionId(String providerSessionId);
}
