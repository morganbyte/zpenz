package io.github.morganbyte.zpenz.ledgerstore;

import io.github.morganbyte.zpenz.model.event.EventType;
import io.github.morganbyte.zpenz.model.event.LedgerEvent;
import io.github.morganbyte.zpenz.model.event.gateways.EventOutbox;
import io.github.morganbyte.zpenz.model.event.gateways.EventSignal;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.ZoneOffset;

/** Guarda el evento junto con el libro y, si se confirma, avisa que hay algo por enviar. */
@Repository
public class PostgresEventOutbox implements EventOutbox {

    private final JdbcClient jdbc;
    private final EventSignal signal;
    private final MeterRegistry metrics;

    public PostgresEventOutbox(JdbcClient jdbc, EventSignal signal, MeterRegistry metrics) {
        this.jdbc = jdbc;
        this.signal = signal;
        this.metrics = metrics;
        // Desde cero: si no, Grafana no vería el primer incremento.
        for (EventType type : EventType.values()) {
            operations(type);
        }
    }

    private Counter operations(EventType type) {
        return metrics.counter("zpenz.ledger.operations", "type", type.key());
    }

    @Override
    public void add(LedgerEvent event) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Un evento se guarda en la transacción de lo que anuncia (ADR-0011)");
        }
        jdbc.sql("""
                        INSERT INTO outbox (id, type, owner_id, resource_id, occurred_at)
                        VALUES (:id, :type, :owner, :resource, :at)""")
                .param("id", event.id())
                .param("type", event.type().key())
                .param("owner", event.owner().value())
                .param("resource", event.resourceId())
                .param("at", event.occurredAt().atOffset(ZoneOffset.UTC))
                .update();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                operations(event.type()).increment();
                signal.eventsAdded();
            }
        });
    }
}
