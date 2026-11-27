package com.carecircle.notification;

import com.carecircle.circle.CircleAccess;
import com.carecircle.circle.CirclePermission;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Security for the WebSocket: checks every STOMP frame a client sends.
 *
 * <ul>
 *   <li><b>CONNECT</b> must carry {@code Authorization: Bearer <access token>}. Browsers can't add
 *       headers to the WebSocket handshake itself, so the token travels in the STOMP CONNECT
 *       frame instead. It's checked with the same JwtDecoder as REST calls (signature, expiry,
 *       issuer). The user is then remembered for the rest of the connection.</li>
 *   <li><b>SUBSCRIBE</b> is only allowed to {@code /topic/circles/{id}}, and only for members of
 *       that circle (the same CircleAccess check as the REST API).</li>
 *   <li><b>SEND</b> is always refused. The simple broker forwards anything sent to /topic/...,
 *       so allowing it would let any connected user post a fake "dose given" into a circle.
 *       Clients change data through the REST API only.</li>
 * </ul>
 * Throwing here stops the frame; the client gets an ERROR frame and is disconnected.
 */
@Component
class StompAuthInterceptor implements ChannelInterceptor {

    private static final Pattern CIRCLE_TOPIC = Pattern.compile("^/topic/circles/(\\d+)$");

    private final JwtDecoder jwtDecoder;
    private final CircleAccess access;

    StompAuthInterceptor(JwtDecoder jwtDecoder, CircleAccess access) {
        this.jwtDecoder = jwtDecoder;
        this.access = access;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor stomp = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (stomp == null || stomp.getCommand() == null) {
            return message; // heartbeats and other non-STOMP traffic
        }
        switch (stomp.getCommand()) {
            case CONNECT -> stomp.setUser(authenticate(stomp));
            case SUBSCRIBE -> authorizeSubscription(stomp);
            case SEND -> throw new AccessDeniedException("Sending messages is not allowed; use the REST API");
            default -> {
                // DISCONNECT, UNSUBSCRIBE, ACK...: nothing to check
            }
        }
        return message;
    }

    private Principal authenticate(StompHeaderAccessor stomp) {
        String header = stomp.getFirstNativeHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw new AccessDeniedException("Log in first: CONNECT needs an Authorization header");
        }
        try {
            Jwt jwt = jwtDecoder.decode(header.substring("Bearer ".length()));
            return new JwtAuthenticationToken(jwt); // getName() is the user id (the token's subject)
        } catch (JwtException e) {
            throw new AccessDeniedException("Your session has expired. Please log in again.");
        }
    }

    private void authorizeSubscription(StompHeaderAccessor stomp) {
        Matcher topic = CIRCLE_TOPIC.matcher(String.valueOf(stomp.getDestination()));
        if (!topic.matches()) {
            throw new AccessDeniedException("Unknown destination: " + stomp.getDestination());
        }
        Principal user = stomp.getUser();
        if (user == null) {
            throw new AccessDeniedException("Log in first");
        }
        // Throws AccessDeniedException("You are not a member of this care circle") for outsiders.
        access.require(Long.parseLong(user.getName()), Long.parseLong(topic.group(1)), CirclePermission.VIEW_CIRCLE);
    }
}
