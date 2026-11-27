package com.carecircle.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The SMS "service" for development and tests: writes each text to the log and remembers the
 * last few hundred, so tests can check who was texted, what, and in which order.
 */
public class FakeNotifier implements Notifier {

    private static final Logger log = LoggerFactory.getLogger(FakeNotifier.class);
    private static final int KEEP = 500;

    public record SentSms(String to, String message, Instant at) {
    }

    // Thread-safe: messages are sent from RabbitMQ listener threads while tests read the list.
    private final List<SentSms> sent = new CopyOnWriteArrayList<>();
    private final Clock clock;

    public FakeNotifier(Clock clock) {
        this.clock = clock;
    }

    @Override
    public void sendSms(String toPhone, String message) {
        log.info("[fake SMS] to {}: {}", toPhone, message);
        sent.add(new SentSms(toPhone, message, clock.instant()));
        if (sent.size() > KEEP) {
            sent.removeFirst();
        }
    }

    /** Texts sent to this number, oldest first. */
    public List<SentSms> sentTo(String phone) {
        return sent.stream().filter(sms -> sms.to().equals(phone)).toList();
    }

    public List<SentSms> sentToAny(List<String> phones) {
        return sent.stream().filter(sms -> phones.contains(sms.to())).toList();
    }
}
