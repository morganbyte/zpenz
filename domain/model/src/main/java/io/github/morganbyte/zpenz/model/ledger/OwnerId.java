package io.github.morganbyte.zpenz.model.ledger;

import java.util.Objects;
import java.util.UUID;

/** La persona dueña de una parte del libro. Cada una solo ve y mueve lo suyo (ADR-0010). */
public record OwnerId(UUID value) {

    public OwnerId {
        Objects.requireNonNull(value, "El dueño es obligatorio");
    }

    public static OwnerId random() {
        return new OwnerId(UUID.randomUUID());
    }
}
