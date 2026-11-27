package com.carecircle.notification;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Checks the exact HTTP request sent to Twilio, against a fake server (MockRestServiceServer),
 * so no real text is ever sent by the tests.
 */
class TwilioNotifierTest {

    private static final SmsProperties.Twilio CONFIG =
            new SmsProperties.Twilio("AC123", "secret-token", "+15005550006", "https://api.twilio.example");

    private MockRestServiceServer twilio;
    private TwilioNotifier notifier;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        twilio = MockRestServiceServer.bindTo(builder).build();
        notifier = new TwilioNotifier(builder, CONFIG);
    }

    @Test
    void postsTheMessageToTwilioWithBasicAuth() {
        twilio.expect(requestTo("https://api.twilio.example/2010-04-01/Accounts/AC123/Messages.json"))
                .andExpect(method(HttpMethod.POST))
                // "AC123:secret-token" in base64
                .andExpect(header("Authorization", "Basic QUMxMjM6c2VjcmV0LXRva2Vu"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(content().formDataContains(java.util.Map.of(
                        "To", "+15550000002", "From", "+15005550006", "Body", "Hello")))
                .andRespond(withSuccess("{\"sid\":\"SM1\"}", MediaType.APPLICATION_JSON));

        notifier.sendSms("+15550000002", "Hello");

        twilio.verify();
    }

    @Test
    void anErrorFromTwilioBecomesANotifierException() {
        twilio.expect(requestTo("https://api.twilio.example/2010-04-01/Accounts/AC123/Messages.json"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> notifier.sendSms("+15550000002", "Hello"))
                .isInstanceOf(Notifier.NotifierException.class);
    }
}
