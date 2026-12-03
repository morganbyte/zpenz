package io.github.morganbyte.zpenz.eventbus;

import io.github.morganbyte.zpenz.model.event.EventType;
import io.github.morganbyte.zpenz.model.event.LedgerEvent;
import io.github.morganbyte.zpenz.model.ledger.OwnerId;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.UUID;

/** El evento como viaja por el broker: JSON solo con identificadores, tipo y fecha. */
record EventMessage(String id, String type, String ownerId, String resourceId, String occurredAt) {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    static byte[] write(LedgerEvent event) {
        return JSON.writeValueAsBytes(new EventMessage(event.id().toString(), event.type().key(),
                event.owner().value().toString(), event.resourceId().toString(), event.occurredAt().toString()));
    }

    static LedgerEvent read(byte[] body) {
        EventMessage m = JSON.readValue(body, EventMessage.class);
        return new LedgerEvent(UUID.fromString(m.id()), EventType.ofKey(m.type()),
                new OwnerId(UUID.fromString(m.ownerId())), UUID.fromString(m.resourceId()), Instant.parse(m.occurredAt()));
    }
}
