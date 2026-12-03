package io.github.morganbyte.zpenz.model.user;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;

/** Token para renovar la sesión: 256 bits aleatorios. La base solo guarda su hash (ADR-0010). */
public record RefreshToken(String value) {

    private static final SecureRandom RANDOM = new SecureRandom();

    public RefreshToken {
        Objects.requireNonNull(value, "El refresh token es obligatorio");
    }

    public static RefreshToken random() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return new RefreshToken(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
    }

    /** SHA-256 en hexadecimal. Basta sin sal: el token es aleatorio, no lo eligió una persona. */
    public String hash() {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public String toString() {
        return "RefreshToken[oculto]";
    }
}
