package com.leaseledger.notification;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OutboxRepository extends JpaRepository<OutboxMessage, Long> {

    List<OutboxMessage> findTop50ByPublishedAtIsNullOrderByIdAsc();

    /** Which of these keys are already in the outbox. One query, however many keys. */
    @Query("select o.dedupKey from OutboxMessage o where o.dedupKey in :keys")
    Set<String> findExistingKeys(Collection<String> keys);
}
