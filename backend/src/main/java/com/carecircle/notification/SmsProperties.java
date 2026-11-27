package com.carecircle.notification;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code carecircle.sms}.
 *
 * @param provider "fake" (default: log only) or "twilio"
 * @param twilio   credentials, only needed for the twilio provider. Set them through environment
 *                 variables (TWILIO_ACCOUNT_SID, ...), never in the code or the repository.
 */
@ConfigurationProperties("carecircle.sms")
public record SmsProperties(String provider, Twilio twilio) {

    public record Twilio(String accountSid, String authToken, String fromNumber, String apiBaseUrl) {
    }
}
