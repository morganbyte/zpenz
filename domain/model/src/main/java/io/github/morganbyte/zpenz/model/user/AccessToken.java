package io.github.morganbyte.zpenz.model.user;

import java.time.Duration;
import java.util.Objects;

/** Token corto con el que se llama a la API. */
public record AccessToken(String value, Duration lifetime) {

    public AccessToken {
        Objects.requireNonNull(value, "El access token es obligatorio");
        Objects.requireNonNull(lifetime, "La duración es obligatoria");
    }

    @Override
    public String toString() {
        return "AccessToken[oculto]";
    }
}
