package com.kulindu.eventservice.publisher;

import com.kulindu.eventservice.dto.EventDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * EventPublisher — the boundary between synchronous and asynchronous worlds.
 *
 * This component is called by the Service Layer AFTER the event is persisted to MySQL.
 * It publishes the event message to RabbitMQ and returns immediately.
 * The calling thread does NOT wait for the Notification Service to process it.
 *
 * This non-blocking publish is what keeps response time under 50ms regardless
 * of how many Firebase pushes the Notification Service needs to send.
 *
 * Message durability:
 * RabbitTemplate with Jackson2JsonMessageConverter sends messages with
 * delivery mode PERSISTENT by default when the queue is durable.
 * This means the message survives a RabbitMQ restart — it's written to disk.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EventPublisher {

    private final RabbitTemplate rabbitTemplate;

    @Value("${app.rabbitmq.exchange}")
    private String exchange;

    @Value("${app.rabbitmq.routing-key}")
    private String routingKey;

    /**
     * Publishes an EventMessage to the events_exchange.
     * RabbitMQ routes it to events_queue via the binding defined in RabbitMQConfig.
     *
     * @param message the event data to publish — never the full entity, only what consumers need
     */
    public void publish(EventDto.EventMessage message) {
        log.info("Publishing event [id={}] to exchange '{}' with routing key '{}'",
                message.getEventId(), exchange, routingKey);

        rabbitTemplate.convertAndSend(exchange, routingKey, message);

        log.info("Event [id={}] published successfully — returning 201 to client now",
                message.getEventId());
    }
}
