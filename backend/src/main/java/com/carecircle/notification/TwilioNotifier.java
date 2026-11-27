package com.carecircle.notification;

import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Sends texts through Twilio's REST API: one HTTPS POST per message, authenticated with the
 * account SID and auth token (HTTP basic auth). Plain RestClient instead of Twilio's SDK: it's a
 * single call, and it keeps the dependency list short.
 *
 * <p>API reference: POST /2010-04-01/Accounts/{AccountSid}/Messages.json with form fields
 * To, From and Body.
 */
public class TwilioNotifier implements Notifier {

    private final RestClient http;
    private final SmsProperties.Twilio twilio;

    public TwilioNotifier(RestClient.Builder http, SmsProperties.Twilio twilio) {
        this.twilio = twilio;
        this.http = http
                .baseUrl(twilio.apiBaseUrl())
                .defaultHeaders(headers -> headers.setBasicAuth(twilio.accountSid(), twilio.authToken()))
                .build();
    }

    @Override
    public void sendSms(String toPhone, String message) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("To", toPhone);
        form.add("From", twilio.fromNumber());
        form.add("Body", message);
        try {
            http.post()
                    .uri("/2010-04-01/Accounts/{sid}/Messages.json", twilio.accountSid())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .toBodilessEntity(); // a 4xx/5xx answer throws
        } catch (RestClientException e) {
            throw new NotifierException("Twilio did not accept the message to " + toPhone, e);
        }
    }
}
