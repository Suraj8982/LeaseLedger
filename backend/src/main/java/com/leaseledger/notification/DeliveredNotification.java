package com.leaseledger.notification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "delivered_notifications")
public class DeliveredNotification {

    @Id
    @Column(name = "dedup_key")
    private String dedupKey;

    @Column(name = "delivered_at", nullable = false)
    private Instant deliveredAt;

    protected DeliveredNotification() {
    }

    public DeliveredNotification(String dedupKey, Instant deliveredAt) {
        this.dedupKey = dedupKey;
        this.deliveredAt = deliveredAt;
    }

    public String getDedupKey() {
        return dedupKey;
    }
}
