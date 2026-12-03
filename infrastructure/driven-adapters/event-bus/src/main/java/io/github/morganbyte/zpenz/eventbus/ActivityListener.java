package io.github.morganbyte.zpenz.eventbus;

import io.github.morganbyte.zpenz.model.event.LedgerEvent;
import io.github.morganbyte.zpenz.usecase.event.ActivityUseCase;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/** Recibe los eventos y los agrega a la actividad de su dueño. */
@Component
public class ActivityListener {

    private final ActivityUseCase activity;

    public ActivityListener(ActivityUseCase activity) {
        this.activity = activity;
    }

    @RabbitListener(queues = EventBusConfig.ACTIVITY_QUEUE)
    public void on(Message message) {
        activity.record(read(message));
    }

    /** Un mensaje ilegible no mejora al reintentar: los reintentos terminan en la cola de fallidos. */
    private static LedgerEvent read(Message message) {
        try {
            return EventMessage.read(message.getBody());
        } catch (RuntimeException e) {
            throw new AmqpRejectAndDontRequeueException("Mensaje ilegible", e);
        }
    }
}
