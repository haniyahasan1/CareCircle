package com.carecircle.notification;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * @param allowedOrigins web pages allowed to open a WebSocket to us (e.g. the frontend's URL).
 *                       Browsers send an Origin header with the handshake; any other site is refused.
 */
@ConfigurationProperties("carecircle.websocket")
public record WebSocketProperties(List<String> allowedOrigins) {
}
