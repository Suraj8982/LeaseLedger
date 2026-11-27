package com.leaseledger.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Used when no mail server is configured: the email is written to the log instead. */
public class LoggingEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingEmailSender.class);

    @Override
    public void send(String to, String subject, String body) {
        log.info("Email not sent (no mail server configured) to={} subject=\"{}\"\n{}", to, subject, body);
    }
}
