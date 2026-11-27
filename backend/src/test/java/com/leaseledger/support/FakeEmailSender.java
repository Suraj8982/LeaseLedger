package com.leaseledger.support;

import com.leaseledger.notification.EmailSender;
import java.util.ArrayList;
import java.util.List;
import org.springframework.context.annotation.Primary;

/** Records emails instead of sending them, and can be told to fail. */
@Primary
public class FakeEmailSender implements EmailSender {

    public record Email(String to, String subject, String body) {
    }

    private final List<Email> sent = new ArrayList<>();
    private volatile boolean failing;

    public void setFailing(boolean failing) {
        this.failing = failing;
    }

    @Override
    public synchronized void send(String to, String subject, String body) {
        if (failing) {
            throw new IllegalStateException("Simulated mail server outage");
        }
        sent.add(new Email(to, subject, body));
    }

    public synchronized List<Email> sentTo(String address) {
        return sent.stream().filter(e -> e.to().equals(address)).toList();
    }
}
