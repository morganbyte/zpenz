package io.github.morganbyte.zpenz.model.user;

import java.util.Objects;

/** Una persona registrada. */
public record User(UserId id, Email email) {

    public User {
        Objects.requireNonNull(id, "El identificador del usuario es obligatorio");
        Objects.requireNonNull(email, "El correo es obligatorio");
    }
}
