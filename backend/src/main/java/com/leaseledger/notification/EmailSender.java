package com.leaseledger.notification;

public interface EmailSender {

    void send(String to, String subject, String body);
}
