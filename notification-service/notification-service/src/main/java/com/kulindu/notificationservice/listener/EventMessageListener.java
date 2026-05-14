package com.kulindu.notificationservice.listener;

import com.kulindu.notificationservice.service.FirebaseNotificationService;
import com.kulindu.notificationservice.service.SubscriptionRepository;
import com.rabbitmq.client.Channel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * EventMessageListener — the heart of the Notification Service.
 *
 * This is the component that wakes up when a message arrives on events_queue.
 * Spring AMQP creates the connection, registers this listener, and handles
 * all networking — we write zero connection management code.
 *
 * ═══════════════════════════════════════════════════════════
 * THE ACK PATTERN — HOW ZERO MESSAGE LOSS IS ACHIEVED
 * ═══════════════════════════════════════════════════════════
 *
 * Acknowledge mode = MANUAL (set in RabbitMQConfig).
 *
 * The message lifecycle:
 *   1. RabbitMQ delivers message to this listener
 *   2. Message is marked "unacknowledged" in RabbitMQ — NOT deleted yet
 *   3. We process: fetch tokens → call Firebase
 *   4. Firebase confirms → we call channel.basicAck()
 *   5. RabbitMQ receives ACK → deletes the message
 *
 * What happens on failure:
 *   - If this method throws before basicAck() → no ACK → RabbitMQ redelivers
 *   - If the container crashes → no ACK → RabbitMQ redelivers on restart
 *   - If Firebase is completely down → exception thrown → no ACK → redelivered later
 *
 * This is exactly how "zero message loss" holds even under failure conditions.
 * The message cannot disappear until we explicitly confirm it was processed.
 *
 * ═══════════════════════════════════════════════════════════
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EventMessageListener {

    private final SubscriptionRepository subscriptionRepository;
    private final FirebaseNotificationService firebaseNotificationService;

    /**
     * Listens on events_queue.
     *
     * @param message      the event data published by Event Management Service
     * @param channel      RabbitMQ channel — used for manual ACK/NACK
     * @param deliveryTag  unique identifier for this delivery — required for ACK
     */
    @RabbitListener(queues = "${app.rabbitmq.queue}")
    public void onEventReceived(
            Map<String, Object> message,
            Channel channel,
            @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) throws IOException {

        Long eventId = null;

        try {
            // Step 1: Extract event data from message
            eventId = message.get("eventId") != null
                    ? Long.parseLong(message.get("eventId").toString())
                    : null;
            String title = (String) message.getOrDefault("title", "New Event");
            String description = (String) message.getOrDefault("description", "");

            log.info("Received event from queue — eventId={}, title='{}'", eventId, title);

            // Step 2: Fetch all subscriber FCM tokens from MySQL
            // This is the query that runs on every event.
            // At scale: cache this in Redis with a short TTL to eliminate DB round trips.
            List<String> fcmTokens = subscriptionRepository.findAllFcmTokens();
            log.info("Fetched {} FCM tokens from subscriptions table", fcmTokens.size());

            if (fcmTokens.isEmpty()) {
                log.warn("No subscribers found — no notifications sent for eventId={}", eventId);
                // ACK the message — it was processed correctly, there were just no subscribers
                channel.basicAck(deliveryTag, false);
                return;
            }

            // Step 3: Send push notification to all subscribers via Firebase
            // sendMulticast() is ONE API call regardless of how many tokens.
            // Firebase handles the fan-out to all devices internally.
            FirebaseNotificationService.DeliveryResult result =
                    firebaseNotificationService.sendToAll(title, description, fcmTokens);

            log.info("Event [id={}] delivery complete — sent to {}/{} subscribers ({:.1f}% success rate)",
                    eventId,
                    result.successCount(),
                    fcmTokens.size(),
                    result.successRate());

            // Log expired tokens — in production these should be removed from subscriptions table
            if (!result.expiredTokens().isEmpty()) {
                log.warn("Event [id={}] — {} tokens returned UNREGISTERED (app uninstalled/token expired). " +
                                "These should be purged from the subscriptions table.",
                        eventId, result.expiredTokens().size());
                // Production enhancement: call a cleanup service to remove expired tokens
            }

            // ─────────────────────────────────────────────────────────
            // STEP 4: ACK THE MESSAGE — ONLY AFTER FIREBASE CONFIRMS
            //
            // This is the line that makes zero message loss possible.
            // If we crash before reaching here, no ACK is sent.
            // RabbitMQ will redeliver the message when we restart.
            //
            // basicAck(deliveryTag, multiple=false):
            //   - deliveryTag: identifies this specific message
            //   - multiple=false: ACK only this message, not all previous unACKed messages
            // ─────────────────────────────────────────────────────────
            channel.basicAck(deliveryTag, false);
            log.info("Event [id={}] — message acknowledged to RabbitMQ", eventId);

        } catch (Exception e) {
            log.error("Failed to process event [id={}]: {}", eventId, e.getMessage(), e);

            // NACK the message — tell RabbitMQ delivery failed
            // basicNack(deliveryTag, multiple=false, requeue=true):
            //   requeue=true: put the message back in the queue for redelivery
            //   Use requeue=false to send to dead letter queue after max retries
            try {
                channel.basicNack(deliveryTag, false, true);
                log.info("Event [id={}] — message NACKed, will be redelivered", eventId);
            } catch (IOException ioException) {
                log.error("Failed to NACK message [id={}]: {}", eventId, ioException.getMessage());
            }
        }
    }
}
