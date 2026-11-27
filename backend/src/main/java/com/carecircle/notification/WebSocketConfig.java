package com.carecircle.notification;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * Live updates over WebSocket, using the STOMP protocol.
 *
 * <p>A WebSocket is one long-lived, two-way connection between browser and server. STOMP adds
 * simple frames on top: CONNECT, SUBSCRIBE to a destination, receive MESSAGEs.
 * <pre>
 *   browser --CONNECT (Authorization: Bearer jwt)-->  /ws
 *   browser --SUBSCRIBE /topic/circles/7----------->  (members of circle 7 only)
 *   server  --MESSAGE {"type":"DOSE_GIVEN",...}---->  every subscriber of circle 7
 * </pre>
 *
 * <p>The "simple broker" is an in-memory topic list inside this app. That's enough for one
 * server. With several servers behind a load balancer, each would only know its own
 * subscribers; you'd then relay through a shared broker (RabbitMQ supports STOMP).
 */
@Configuration
@EnableWebSocketMessageBroker
class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final StompAuthInterceptor authInterceptor;
    private final WebSocketProperties properties;

    WebSocketConfig(StompAuthInterceptor authInterceptor, WebSocketProperties properties) {
        this.authInterceptor = authInterceptor;
        this.properties = properties;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns(properties.allowedOrigins().toArray(String[]::new));
        // Error frames carry a readable reason ("You are not a member of this care circle").
        registry.setErrorHandler(new ReadableStompErrorHandler());
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic");
    }

    /** Every frame a client sends passes through the interceptor before anything else sees it. */
    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(authInterceptor);
    }
}
