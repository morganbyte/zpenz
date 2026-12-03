package io.github.morganbyte.zpenz.usecase.event;

import io.github.morganbyte.zpenz.model.event.gateways.EventPublisher;
import io.github.morganbyte.zpenz.model.event.gateways.PendingEvents;

import java.util.Objects;

/** Envía al broker los eventos que esperan (ADR-0011). */
public class RelayEventsUseCase {

    static final int BATCH = 50;

    private final PendingEvents pending;
    private final EventPublisher publisher;

    public RelayEventsUseCase(PendingEvents pending, EventPublisher publisher) {
        this.pending = Objects.requireNonNull(pending);
        this.publisher = Objects.requireNonNull(publisher);
    }

    /** @return si no quedó ninguno por enviar */
    public boolean relayAll() {
        while (true) {
            PendingEvents.Result result = pending.relay(BATCH, publisher::publish);
            if (result.failed()) {
                return false;
            }
            if (result.sent() < BATCH) {
                return true;
            }
        }
    }
}
