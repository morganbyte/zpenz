package io.github.morganbyte.zpenz.model.event.gateways;

import io.github.morganbyte.zpenz.model.event.LedgerEvent;

import java.util.function.Predicate;

/** Puerto de los eventos que esperan envío. */
public interface PendingEvents {

    /** @param sent cuántos se enviaron @param failed si uno falló: los que siguen esperan */
    record Result(int sent, boolean failed) {
    }

    /**
     * Envía en orden hasta {@code limit} eventos y marca los que {@code send} confirma. Se detiene
     * en el primero que falla. Dos procesos a la vez no toman el mismo evento.
     */
    Result relay(int limit, Predicate<LedgerEvent> send);
}
