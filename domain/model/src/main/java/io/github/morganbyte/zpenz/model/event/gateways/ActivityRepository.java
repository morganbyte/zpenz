package io.github.morganbyte.zpenz.model.event.gateways;

import io.github.morganbyte.zpenz.model.event.LedgerEvent;
import io.github.morganbyte.zpenz.model.ledger.OwnerId;

import java.util.List;

/** Puerto de la actividad de cada persona: los eventos recibidos en los últimos 30 días. */
public interface ActivityRepository {

    /** Guarda el evento. Si ya estaba, no hace nada. */
    void record(LedgerEvent event);

    /** Lo más reciente primero. */
    List<LedgerEvent> latest(OwnerId owner, int limit);
}
