package com.carecircle.notification;

import com.carecircle.dose.TimelineChangedEvent;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Broadcasts every timeline change to the circle's WebSocket topic, so every open timeline
 * re-fetches within a second.
 *
 * <p>AFTER_COMMIT: a browser that re-fetches as soon as it hears the news must find the change
 * already saved. If the transaction rolls back, nothing is sent. LOWEST_PRECEDENCE: runs after
 * the cache has been cleared (dose.TimelineCacheInvalidator), so the re-fetch isn't served stale.
 */
@Component
class LiveUpdatePublisher {

    private final SimpMessagingTemplate messaging;

    LiveUpdatePublisher(SimpMessagingTemplate messaging) {
        this.messaging = messaging;
    }

    public static String topicFor(Long circleId) {
        return "/topic/circles/" + circleId;
    }

    @Order(Ordered.LOWEST_PRECEDENCE)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void broadcast(TimelineChangedEvent event) {
        messaging.convertAndSend(topicFor(event.circleId()), event); // sent as JSON
    }
}
