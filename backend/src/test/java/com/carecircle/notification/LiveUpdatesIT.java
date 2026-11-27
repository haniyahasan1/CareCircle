package com.carecircle.notification;

import com.carecircle.AbstractIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Live updates end to end: a real STOMP client connects to the running server over a real
 * WebSocket, exactly as the browser does.
 */
class LiveUpdatesIT extends AbstractIntegrationTest {

    @LocalServerPort
    int port;

    private WebSocketStompClient stompClient;
    private final List<StompSession> sessions = new ArrayList<>();

    private TestUser sara;
    private TestUser omar;
    private long circleId;

    @BeforeEach
    void setUp() throws Exception {
        stompClient = new WebSocketStompClient(new StandardWebSocketClient());
        // Events arrive as JSON (content-type application/json); read them as JSON trees.
        stompClient.setMessageConverter(new MappingJackson2MessageConverter());
        sara = registerUser("Sara");
        circleId = createCircle(sara, "Grandma Rose");
        omar = joinCircle(sara, circleId, "Omar", "CAREGIVER");
    }

    @AfterEach
    void disconnect() {
        sessions.stream().filter(StompSession::isConnected).forEach(StompSession::disconnect);
        stompClient.stop();
    }

    /** Records everything the server sends: MESSAGE bodies and ERROR frames. */
    private static class Recorder extends StompSessionHandlerAdapter {
        final BlockingQueue<JsonNode> messages = new LinkedBlockingQueue<>();
        final BlockingQueue<String> errors = new LinkedBlockingQueue<>();

        @Override
        public Type getPayloadType(StompHeaders headers) {
            return headers.containsKey("message") ? byte[].class : JsonNode.class;
        }

        @Override
        public void handleFrame(StompHeaders headers, Object payload) {
            if (headers.containsKey("message")) { // ERROR frames carry a "message" header
                errors.add(headers.getFirst("message"));
            } else {
                messages.add((JsonNode) payload);
            }
        }

        @Override
        public void handleException(StompSession session, StompCommand command, StompHeaders headers,
                                    byte[] payload, Throwable exception) {
            errors.add(String.valueOf(exception.getMessage()));
        }
    }

    private StompSession connect(String accessToken, Recorder recorder) throws Exception {
        StompHeaders connectHeaders = new StompHeaders();
        if (accessToken != null) {
            connectHeaders.add("Authorization", "Bearer " + accessToken);
        }
        StompSession session = stompClient.connectAsync("ws://localhost:" + port + "/ws",
                new WebSocketHttpHeaders(), connectHeaders, recorder).get(5, TimeUnit.SECONDS);
        sessions.add(session);
        return session;
    }

    /** Connects as {@code user} and subscribes to the circle's topic. */
    private Recorder listenAs(TestUser user, long circle) throws Exception {
        Recorder recorder = new Recorder();
        StompSession session = connect(user.accessToken(), recorder);
        session.subscribe("/topic/circles/" + circle, recorder);
        // A receipt-less SUBSCRIBE is asynchronous; a short pause makes sure it's registered
        // before the test triggers an event.
        Thread.sleep(200);
        return recorder;
    }

    private JsonNode nextMessage(Recorder recorder) throws Exception {
        JsonNode message = recorder.messages.poll(1, TimeUnit.SECONDS); // "within a second"
        assertThat(message).as("a live update within one second").isNotNull();
        return message;
    }

    @Test
    void aDoseGivenByOneCaregiverReachesAnotherWithinASecond() throws Exception {
        Recorder omarsScreen = listenAs(omar, circleId);
        long doseId = createDueDose(sara, circleId);

        perform(post("/api/doses/{id}/administer", doseId), sara).andExpect(status().isOk());

        JsonNode event = nextMessage(omarsScreen);
        assertThat(event.get("type").asText()).isEqualTo("DOSE_GIVEN");
        assertThat(event.get("circleId").asLong()).isEqualTo(circleId);
        assertThat(event.get("doseId").asLong()).isEqualTo(doseId);
        assertThat(event.get("medicationName").asText()).isEqualTo("Fictionalol");
        assertThat(event.at("/actor/name").asText()).isEqualTo("Sara");
    }

    @Test
    void skipsAndScheduleChangesAreAnnouncedToo() throws Exception {
        Recorder omarsScreen = listenAs(omar, circleId);
        long doseId = createDueDose(sara, circleId);
        long medicationId = jdbc.queryForObject("select medication_id from scheduled_doses where id = ?", Long.class,
                doseId);

        perform(post("/api/doses/{id}/skip", doseId), sara, Map.of("reason", "Refused")).andExpect(status().isOk());
        assertThat(nextMessage(omarsScreen).get("type").asText()).isEqualTo("DOSE_SKIPPED");

        perform(put("/api/circles/{c}/medications/{m}", circleId, medicationId), sara, medicationBody("Renamed"))
                .andExpect(status().isOk());
        assertThat(nextMessage(omarsScreen).get("type").asText()).isEqualTo("TIMELINE_CHANGED");
    }

    @Test
    void eventsStayInsideTheirCircle() throws Exception {
        TestUser priya = registerUser("Priya");
        long otherCircle = createCircle(priya, "Uncle Ben");
        Recorder priyasScreen = listenAs(priya, otherCircle);

        perform(post("/api/doses/{id}/administer", createDueDose(sara, circleId)), sara).andExpect(status().isOk());

        assertThat(priyasScreen.messages.poll(500, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    void aFailedChangeIsNotAnnounced() throws Exception {
        Recorder omarsScreen = listenAs(omar, circleId);
        long doseId = createDueDose(sara, circleId);
        perform(post("/api/doses/{id}/administer", doseId), sara).andExpect(status().isOk());
        nextMessage(omarsScreen);

        perform(post("/api/doses/{id}/administer", doseId), omar).andExpect(status().isConflict()); // rolled back

        assertThat(omarsScreen.messages.poll(500, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    void connectingWithoutATokenIsRefused() throws Exception {
        Recorder recorder = new Recorder();
        try {
            connect(null, recorder);
        } catch (Exception expected) {
            // also acceptable: the connection is closed before CONNECTED arrives
        }

        assertThat(recorder.errors.poll(2, TimeUnit.SECONDS)).contains("Authorization");
    }

    @Test
    void connectingWithABadTokenIsRefused() throws Exception {
        Recorder recorder = new Recorder();
        try {
            connect("not-a-real-token", recorder);
        } catch (Exception expected) {
            // also acceptable
        }

        assertThat(recorder.errors.poll(2, TimeUnit.SECONDS)).contains("session has expired");
    }

    @Test
    void outsidersCannotSubscribeToACircle() throws Exception {
        TestUser outsider = registerUser("Outsider");
        Recorder recorder = new Recorder();
        StompSession session = connect(outsider.accessToken(), recorder);

        session.subscribe("/topic/circles/" + circleId, recorder);

        assertThat(recorder.errors.poll(2, TimeUnit.SECONDS)).isEqualTo("You are not a member of this care circle");
        perform(post("/api/doses/{id}/administer", createDueDose(sara, circleId)), sara).andExpect(status().isOk());
        assertThat(recorder.messages.poll(500, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    void onlyCircleTopicsCanBeSubscribedTo() throws Exception {
        Recorder recorder = new Recorder();
        StompSession session = connect(sara.accessToken(), recorder);

        session.subscribe("/topic/everything", recorder);

        assertThat(recorder.errors.poll(2, TimeUnit.SECONDS)).startsWith("Unknown destination");
    }

    @Test
    void clientsCannotSendFakeEvents() throws Exception {
        Recorder omarsScreen = listenAs(omar, circleId);
        Recorder sarasConnection = new Recorder();
        StompSession sarasSession = connect(sara.accessToken(), sarasConnection);

        // Without the SEND rule, this would reach Omar as if it were a real event.
        sarasSession.send("/topic/circles/" + circleId, "{\"type\":\"DOSE_GIVEN\",\"doseId\":1}");

        assertThat(sarasConnection.errors.poll(2, TimeUnit.SECONDS)).contains("not allowed");
        assertThat(omarsScreen.messages.poll(500, TimeUnit.MILLISECONDS)).isNull();
    }
}
