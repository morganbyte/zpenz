package io.github.morganbyte.zpenz.eventbus;

import io.github.morganbyte.zpenz.model.event.LedgerEvent;
import io.github.morganbyte.zpenz.model.event.gateways.EventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Envía y espera a que RabbitMQ confirme que lo recibió y lo puso en una cola. */
@Component
public class RabbitEventPublisher implements EventPublisher {

    private static final Logger LOG = LoggerFactory.getLogger(RabbitEventPublisher.class);
    private static final long CONFIRM_SECONDS = 5;

    private final RabbitTemplate rabbit;

    public RabbitEventPublisher(RabbitTemplate rabbit) {
        this.rabbit = rabbit;
    }

    @Override
    public boolean publish(LedgerEvent event) {
        Message message = MessageBuilder.withBody(EventMessage.write(event))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setMessageId(event.id().toString())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .build();
        CorrelationData correlation = new CorrelationData(event.id().toString());
        try {
            rabbit.send(EventBusConfig.EXCHANGE, event.type().key(), message, correlation);
            boolean received = correlation.getFuture().get(CONFIRM_SECONDS, TimeUnit.SECONDS).ack()
                    && correlation.getReturned() == null;
            if (!received) {
                LOG.warn("El broker no aceptó el evento {}", event.id());
            }
            return received;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (AmqpException | ExecutionException | TimeoutException e) {
            LOG.warn("No se pudo enviar el evento {}: {}", event.id(), e.getClass().getSimpleName());
            return false;
        }
    }
}
