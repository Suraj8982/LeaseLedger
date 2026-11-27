package com.leaseledger.notification;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliveredNotificationRepository extends JpaRepository<DeliveredNotification, String> {
}
