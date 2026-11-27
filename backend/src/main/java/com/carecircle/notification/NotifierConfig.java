package com.carecircle.notification;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import java.time.Clock;

/**
 * Chooses the Notifier from {@code carecircle.sms.provider}. Exactly one of these beans exists,
 * and everything else just asks for "a Notifier".
 */
@Configuration
class NotifierConfig {

    @Bean
    @ConditionalOnProperty(name = "carecircle.sms.provider", havingValue = "twilio")
    Notifier twilioNotifier(RestClient.Builder http, SmsProperties properties) {
        return new TwilioNotifier(http, properties.twilio());
    }

    @Bean
    @ConditionalOnProperty(name = "carecircle.sms.provider", havingValue = "fake", matchIfMissing = true)
    Notifier fakeNotifier(Clock clock) {
        return new FakeNotifier(clock);
    }
}
