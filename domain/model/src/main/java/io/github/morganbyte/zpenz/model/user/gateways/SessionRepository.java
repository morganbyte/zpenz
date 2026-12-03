package io.github.morganbyte.zpenz.model.user.gateways;

import io.github.morganbyte.zpenz.model.user.RefreshToken;
import io.github.morganbyte.zpenz.model.user.UserId;

import java.time.Duration;
import java.util.Optional;

/** Puerto de las sesiones y sus refresh tokens (ADR-0010). */
public interface SessionRepository {

    /** Abre una sesión con su primer refresh token. */
    void open(UserId user, RefreshToken token, Duration lifetime);

    /**
     * Cambia un refresh token por otro de la misma sesión. Si el token ya se había usado, cierra
     * la sesión. Dos cambios simultáneos del mismo token no pueden pasar los dos.
     *
     * @return el dueño de la sesión, o vacío si el token no sirve
     */
    Optional<UserId> rotate(RefreshToken current, RefreshToken next, Duration lifetime);

    /** Cierra la sesión del token. Si no existe, no hace nada. */
    void close(RefreshToken token);
}
