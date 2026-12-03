package io.github.morganbyte.zpenz.usecase.user;

import io.github.morganbyte.zpenz.model.user.Email;
import io.github.morganbyte.zpenz.model.user.InvalidCredentialsException;
import io.github.morganbyte.zpenz.model.user.InvalidSessionException;
import io.github.morganbyte.zpenz.model.user.Password;
import io.github.morganbyte.zpenz.model.user.RefreshToken;
import io.github.morganbyte.zpenz.model.user.UserId;
import io.github.morganbyte.zpenz.model.user.gateways.AccessTokens;
import io.github.morganbyte.zpenz.model.user.gateways.PasswordHasher;
import io.github.morganbyte.zpenz.model.user.gateways.SessionRepository;
import io.github.morganbyte.zpenz.model.user.gateways.UserRepository;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/** Entrar, renovar la sesión y salir (ADR-0010). */
public class SessionUseCase {

    static final Duration REFRESH_LIFETIME = Duration.ofDays(30);

    private final UserRepository users;
    private final PasswordHasher hasher;
    private final SessionRepository sessions;
    private final AccessTokens accessTokens;

    public SessionUseCase(UserRepository users, PasswordHasher hasher, SessionRepository sessions,
                          AccessTokens accessTokens) {
        this.users = Objects.requireNonNull(users);
        this.hasher = Objects.requireNonNull(hasher);
        this.sessions = Objects.requireNonNull(sessions);
        this.accessTokens = Objects.requireNonNull(accessTokens);
    }

    /** @throws InvalidCredentialsException si falla el correo o la contraseña, sin decir cuál */
    public Tokens login(Email email, String password) {
        Optional<UserRepository.Credentials> found = users.findByEmail(email);
        // Sin usuario se compara con un hash de nadie: la respuesta tarda lo mismo.
        String hash = found.map(UserRepository.Credentials::passwordHash).orElseGet(hasher::decoyHash);
        // bcrypt ignora lo que pasa de 72 bytes: una contraseña más larga nunca es válida.
        boolean matches = hasher.matches(password, hash) && Password.fits(password);
        if (found.isEmpty() || !matches) {
            throw new InvalidCredentialsException();
        }
        UserId user = found.get().user().id();
        RefreshToken refresh = RefreshToken.random();
        sessions.open(user, refresh, REFRESH_LIFETIME);
        return new Tokens(accessTokens.issue(user), refresh);
    }

    /** @throws InvalidSessionException si el token no existe, venció, ya se usó o su sesión se cerró */
    public Tokens refresh(RefreshToken current) {
        RefreshToken next = RefreshToken.random();
        UserId user = sessions.rotate(current, next, REFRESH_LIFETIME).orElseThrow(InvalidSessionException::new);
        return new Tokens(accessTokens.issue(user), next);
    }

    public void logout(RefreshToken token) {
        sessions.close(token);
    }
}
