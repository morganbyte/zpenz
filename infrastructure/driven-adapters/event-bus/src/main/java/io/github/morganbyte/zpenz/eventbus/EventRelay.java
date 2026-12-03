package io.github.morganbyte.zpenz.eventbus;

import io.github.morganbyte.zpenz.model.event.gateways.EventSignal;
import io.github.morganbyte.zpenz.usecase.event.RelayEventsUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Envía los eventos en un hilo propio: al arrancar, después de cada operación y, si algo falla,
 * con reintentos cada vez más espaciados. Sin nada pendiente no consulta la base, para que Neon
 * se pueda dormir (ADR-0011).
 */
@Component
public class EventRelay implements EventSignal, DisposableBean {

    private static final Logger LOG = LoggerFactory.getLogger(EventRelay.class);
    static final long FIRST_RETRY_SECONDS = 5;
    static final long MAX_RETRY_SECONDS = 600;

    private final ObjectProvider<RelayEventsUseCase> relay;
    private final ScheduledExecutorService worker = new ScheduledThreadPoolExecutor(1,
            Thread.ofPlatform().daemon().name("event-relay").factory());
    private final AtomicBoolean queued = new AtomicBoolean();
    private final AtomicBoolean retryScheduled = new AtomicBoolean();
    private final AtomicLong retrySeconds = new AtomicLong(FIRST_RETRY_SECONDS);

    public EventRelay(ObjectProvider<RelayEventsUseCase> relay) {
        this.relay = relay;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        eventsAdded();
    }

    /**
     * No espera el envío. Si ya hay un envío en cola, ese se lleva también el evento nuevo; si hay
     * un reintento programado, se espera a ese para no insistirle a un broker caído.
     */
    @Override
    public void eventsAdded() {
        if (retryScheduled.get()) {
            return;
        }
        submit();
    }

    private void submit() {
        if (queued.compareAndSet(false, true)) {
            try {
                worker.execute(this::run);
            } catch (RejectedExecutionException e) {
                // La aplicación se está apagando: se enviará al arrancar.
                queued.set(false);
            }
        }
    }

    private void run() {
        // Antes de leer: un evento que llegue desde aquí pone otro envío en cola.
        queued.set(false);
        boolean done = false;
        try {
            done = relay.getObject().relayAll();
        } catch (RuntimeException e) {
            LOG.warn("No se pudieron enviar los eventos pendientes: {}", e.toString());
        }
        if (done) {
            retrySeconds.set(FIRST_RETRY_SECONDS);
        } else {
            scheduleRetry();
        }
    }

    private void scheduleRetry() {
        if (!retryScheduled.compareAndSet(false, true)) {
            return;
        }
        try {
            worker.schedule(() -> {
                retryScheduled.set(false);
                submit();
            }, retrySeconds.getAndUpdate(s -> Math.min(s * 2, MAX_RETRY_SECONDS)), TimeUnit.SECONDS);
        } catch (RejectedExecutionException e) {
            retryScheduled.set(false);
        }
    }

    @Override
    public void destroy() {
        worker.shutdownNow();
    }
}
