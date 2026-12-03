package io.github.morganbyte.zpenz.model.user;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** Una contraseña nueva, sin cifrar. Nunca se guarda ni se escribe en los logs (ADR-0010). */
public record Password(String value) {

    public static final int MIN_LENGTH = 12;
    /** Límite de bcrypt. */
    public static final int MAX_BYTES = 72;

    public Password {
        Objects.requireNonNull(value, "La contraseña es obligatoria");
        if (value.codePointCount(0, value.length()) < MIN_LENGTH) {
            throw new IllegalArgumentException("La contraseña debe tener al menos " + MIN_LENGTH + " caracteres");
        }
        if (!fits(value)) {
            throw new IllegalArgumentException("La contraseña no puede pasar de " + MAX_BYTES + " bytes");
        }
    }

    /** Si cabe en bcrypt sin recortarse. */
    public static boolean fits(String value) {
        return value.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES;
    }

    @Override
    public String toString() {
        return "Password[oculta]";
    }
}
