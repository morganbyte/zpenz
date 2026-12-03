package io.github.morganbyte.zpenz.model.user;

import java.util.Objects;
import java.util.UUID;

public record UserId(UUID value) {

    public UserId {
        Objects.requireNonNull(value, "El identificador del usuario es obligatorio");
    }

    public static UserId random() {
        return new UserId(UUID.randomUUID());
    }
}
