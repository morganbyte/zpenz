package io.github.morganbyte.zpenz.model.event.gateways;

import io.github.morganbyte.zpenz.model.event.LedgerEvent;

/** Puerto que envía un evento al broker. */
public interface EventPublisher {

    /** @return si el broker confirmó que lo recibió */
    boolean publish(LedgerEvent event);
}
