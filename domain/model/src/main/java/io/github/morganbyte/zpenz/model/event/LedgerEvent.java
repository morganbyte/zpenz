package io.github.morganbyte.zpenz.model.event;

import io.github.morganbyte.zpenz.model.ledger.OwnerId;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Algo que pasó en el libro (ADR-0011). Solo lleva identificadores: ni montos, ni nombres, ni
 * descripciones, porque viaja por un servicio de un tercero.
 */
public record LedgerEvent(UUID id, EventType type, OwnerId owner, UUID resourceId, Instant occurredAt) {

    public LedgerEvent {
        Objects.requireNonNull(id, "El identificador del evento es obligatorio");
        Objects.requireNonNull(type, "El tipo del evento es obligatorio");
        Objects.requireNonNull(owner, "El dueño del evento es obligatorio");
        Objects.requireNonNull(resourceId, "El recurso del evento es obligatorio");
        Objects.requireNonNull(occurredAt, "La fecha del evento es obligatoria");
    }

    /** PostgreSQL guarda microsegundos: se recorta para que lo guardado sea igual a lo creado. */
    public static LedgerEvent now(EventType type, OwnerId owner, UUID resourceId) {
        return new LedgerEvent(UUID.randomUUID(), type, owner, resourceId, Instant.now().truncatedTo(ChronoUnit.MICROS));
    }
}
