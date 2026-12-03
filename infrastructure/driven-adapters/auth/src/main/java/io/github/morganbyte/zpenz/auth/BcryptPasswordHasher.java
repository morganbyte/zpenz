package io.github.morganbyte.zpenz.auth;

import io.github.morganbyte.zpenz.model.user.gateways.PasswordHasher;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Contraseñas con bcrypt, costo 10 (ADR-0010). */
@Component
public class BcryptPasswordHasher implements PasswordHasher {

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(10);
    private final String decoy = encoder.encode(UUID.randomUUID().toString());

    @Override
    public String hash(String password) {
        return encoder.encode(password);
    }

    @Override
    public boolean matches(String password, String hash) {
        return encoder.matches(password, hash);
    }

    @Override
    public String decoyHash() {
        return decoy;
    }
}
