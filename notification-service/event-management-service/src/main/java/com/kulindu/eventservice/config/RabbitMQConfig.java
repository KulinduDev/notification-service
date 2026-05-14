package com.kulindu.eventservice.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ configuration.
 *
 * We declare:
 *  - A durable Queue   : survives RabbitMQ restart, messages not lost
 *  - A DirectExchange  : routes messages by exact routing key match
 *  - A Binding         : ties the queue to the exchange via the routing key
 *
 * Durable = true on both queue and exchange is critical.
 * If either is non-durable, a RabbitMQ restart empties the queue — zero message loss claim fails.
 */
@Configuration
public class RabbitMQConfig {

    @Value("${app.rabbitmq.queue}")
    private String queueName;

    @Value("${app.rabbitmq.exchange}")
    private String exchangeName;

    @Value("${app.rabbitmq.routing-key}")
    private String routingKey;

    /**
     * Durable queue — persists across RabbitMQ restarts.
     * Messages in this queue survive broker restart because we also set
     * message persistence in the publisher (MessageProperties.PERSISTENT_TEXT_PLAIN).
     */
    @Bean
    public Queue eventsQueue() {
        return new Queue(queueName, true); // true = durable
    }

    /**
     * Direct exchange — routes each message to the queue whose binding key
     * exactly matches the message's routing key.
     * Durable so it survives broker restart.
     */
    @Bean
    public DirectExchange eventsExchange() {
        return new DirectExchange(exchangeName, true, false);
    }

    /**
     * Binding — connects the queue to the exchange via the routing key.
     * When the publisher sends to the exchange with routing key "events_routing_key",
     * RabbitMQ delivers to events_queue.
     */
    @Bean
    public Binding eventsBinding(Queue eventsQueue, DirectExchange eventsExchange) {
        return BindingBuilder
                .bind(eventsQueue)
                .to(eventsExchange)
                .with(routingKey);
    }

    /**
     * JSON message converter.
     * Serialises Java objects to JSON before publishing.
     * The Notification Service uses the same converter to deserialise.
     * Without this, Spring uses Java serialisation — fragile across service boundaries.
     */
    @Bean
    public MessageConverter jsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    /**
     * RabbitTemplate configured with the JSON converter.
     * This is what EventPublisher uses to send messages.
     */
    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(jsonMessageConverter());
        return template;
    }
}
