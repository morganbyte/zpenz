package io.github.morganbyte.zpenz.model.user.gateways;

/** Puerto para guardar contraseñas sin poder leerlas (ADR-0010). */
public interface PasswordHasher {

    String hash(String password);

    boolean matches(String password, String hash);

    /** Un hash válido que no es de nadie: comprobarlo tarda lo mismo que uno real. */
    String decoyHash();
}
