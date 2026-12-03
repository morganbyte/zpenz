package io.github.morganbyte.zpenz.model.event.gateways;

import io.github.morganbyte.zpenz.model.event.LedgerEvent;

/** Puerto que guarda un evento en la misma transacción que el libro (ADR-0011). */
public interface EventOutbox {

    /** @throws IllegalStateException si no hay una transacción abierta */
    void add(LedgerEvent event);
}
