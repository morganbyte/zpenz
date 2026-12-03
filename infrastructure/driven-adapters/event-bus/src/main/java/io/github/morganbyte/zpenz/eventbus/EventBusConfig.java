package io.github.morganbyte.zpenz.eventbus;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.ContainerCustomizer;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.backoff.ExponentialBackOff;

/** Lo que se crea en el broker (ADR-0011). Se vuelve a crear solo en cada conexión. */
@Configuration
public class EventBusConfig {

    static final String EXCHANGE = "zpenz.events";
    static final String ACTIVITY_QUEUE = "zpenz.activity";
    static final String FAILED_EXCHANGE = "zpenz.events.failed";
    static final String FAILED_QUEUE = "zpenz.activity.failed";

    @Bean
    Declarables eventTopology() {
        TopicExchange events = new TopicExchange(EXCHANGE);
        FanoutExchange failed = new FanoutExchange(FAILED_EXCHANGE);
        Queue activity = QueueBuilder.durable(ACTIVITY_QUEUE).deadLetterExchange(FAILED_EXCHANGE).build();
        // Con límite: nadie la lee sola y el plan gratuito admite 10 000 mensajes en espera.
        Queue activityFailed = QueueBuilder.durable(FAILED_QUEUE).maxLength(1000L).build();
        Binding all = BindingBuilder.bind(activity).to(events).with("#");
        Binding allFailed = BindingBuilder.bind(activityFailed).to(failed);
        return new Declarables(events, failed, activity, activityFailed, all, allFailed);
    }

    /** Si el broker no responde, se reintenta cada vez más espaciado y la aplicación sigue. */
    @Bean
    ContainerCustomizer<SimpleMessageListenerContainer> patientListener() {
        return container -> {
            container.setMissingQueuesFatal(false);
            ExponentialBackOff backOff = new ExponentialBackOff(5_000, 2);
            backOff.setMaxInterval(300_000);
            container.setRecoveryBackOff(backOff);
        };
    }
}
