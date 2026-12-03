package io.github.morganbyte.zpenz.model.user;

import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/** Un correo, siempre en minúsculas: dos formas de escribirlo son la misma persona (ADR-0010). */
public record Email(String value) {

    public static final int MAX_LENGTH = 254;
    private static final Pattern SHAPE = Pattern.compile("[!-?A-~]+@[!-?A-~]+");

    public Email {
        Objects.requireNonNull(value, "El correo es obligatorio");
        value = value.strip().toLowerCase(Locale.ROOT);
        if (value.length() > MAX_LENGTH || !SHAPE.matcher(value).matches()) {
            throw new IllegalArgumentException("El correo no es válido");
        }
    }
}
