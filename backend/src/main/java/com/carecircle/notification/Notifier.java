package com.carecircle.notification;

/**
 * Sends a text message. The rest of the app only knows this interface, not which SMS
 * service is behind it, so the real one (Twilio) and the fake one (logs only) are swapped by
 * configuration, and tests never send real texts.
 */
public interface Notifier {

    /**
     * @param toPhone international format, e.g. +14165550123
     * @throws NotifierException if the message could not be sent
     */
    void sendSms(String toPhone, String message);

    class NotifierException extends RuntimeException {
        public NotifierException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
