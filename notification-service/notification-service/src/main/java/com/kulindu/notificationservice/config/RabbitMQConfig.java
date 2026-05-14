package com.kulindu.notificationservice.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ configuration for the Notification Service.
 *
 * Key setting: acknowledge-mode = MANUAL
 *
 * This is the technical implementation of "zero message loss."
 *
 * With AUTO acknowledgment (Spring default), the message is ACKed when
 * it's delivered to the listener method. If the listener crashes while
 * processing, the message is gone.
 *
 * With MANUAL acknowledgment, the listener receives a Channel object
 * and must explicitly call channel.basicAck() to confirm processing.
 * Spring AMQP does NOT delete the message until basicAck() is called.
 *
 * In our listener: basicAck() is called AFTER Firebase confirms delivery.
 * Crash before that point → no ACK → RabbitMQ redelivers. Zero message loss.
 */
@Configuration
public class RabbitMQConfig {

    @Value("${app.rabbitmq.queue}")
    private String queueName;

    @Value("${app.rabbitmq.exchange}")
    private String exchangeName;

    @Value("${app.rabbitmq.routing-key}")
    private String routingKey;

    @Bean
    public Queue eventsQueue() {
        return new Queue(queueName, true);
    }

    @Bean
    public DirectExchange eventsExchange() {
        return new DirectExchange(exchangeName, true, false);
    }

    @Bean
    public Binding eventsBinding(Queue eventsQueue, DirectExchange eventsExchange) {
        return BindingBuilder.bind(eventsQueue).to(eventsExchange).with(routingKey);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(jsonMessageConverter());
        return template;
    }

    /**
     * Listener container factory with MANUAL acknowledgment.
     *
     * prefetchCount = 1: only one message is delivered to this consumer at a time.
     * The next message is not delivered until the current one is ACKed.
     * This prevents overwhelming the consumer with unprocessed messages.
     *
     * When scaling (running multiple Notification Service instances),
     * each instance has its own container with prefetch=1.
     * RabbitMQ distributes messages across all active consumers.
     */
    @Bean
    public SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(
            ConnectionFactory connectionFactory) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        factory.setConnectionFactory(connectionFactory);
        factory.setMessageConverter(jsonMessageConverter());
        factory.setAcknowledgeMode(AcknowledgeMode.MANUAL);
        factory.setPrefetchCount(1);
        return factory;
    }
}
