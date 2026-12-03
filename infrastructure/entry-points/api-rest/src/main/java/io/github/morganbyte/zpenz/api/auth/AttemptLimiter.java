package io.github.morganbyte.zpenz.api.auth;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * Máximo de intentos de registro y de inicio de sesión (ADR-0010). Vive en memoria. No usa la IP:
 * detrás de un proxy, el cliente puede falsificarla.
 */
@Component
public class AttemptLimiter {

    static final Duration LOGIN_WINDOW = Duration.ofMinutes(15);
    static final Duration REGISTER_WINDOW = Duration.ofHours(1);
    private static final int MAX_TRACKED = 10_000;

    private record Window(Instant ends, int count) {
    }

    private final Map<String, Window> windows = new HashMap<>();
    private final Clock clock;
    private final int loginsPerEmail;
    private final int logins;
    private final int registrations;

    @Autowired
    public AttemptLimiter(@Value("${zpenz.limits.logins-per-email:10}") int loginsPerEmail,
                          @Value("${zpenz.limits.logins:200}") int logins,
                          @Value("${zpenz.limits.registrations:20}") int registrations) {
        this(Clock.systemUTC(), loginsPerEmail, logins, registrations);
    }

    AttemptLimiter(Clock clock, int loginsPerEmail, int logins, int registrations) {
        this.clock = clock;
        this.loginsPerEmail = loginsPerEmail;
        this.logins = logins;
        this.registrations = registrations;
    }

    /** Cuenta un intento de entrar. @throws TooManyAttemptsException si ya hubo demasiados */
    public synchronized void login(String email) {
        // Primero el correo: los intentos rechazados por correo no gastan el cupo de todos.
        count("email:" + email, LOGIN_WINDOW, loginsPerEmail);
        count("logins", LOGIN_WINDOW, logins);
    }

    /** Entrar bien borra los intentos fallidos de ese correo. */
    public synchronized void loginSucceeded(String email) {
        windows.remove("email:" + email);
    }

    /** Cuenta un registro. @throws TooManyAttemptsException si ya hubo demasiados */
    public synchronized void register() {
        count("registrations", REGISTER_WINDOW, registrations);
    }

    private void count(String key, Duration length, int max) {
        Instant now = clock.instant();
        Window window = windows.get(key);
        if (window == null || !now.isBefore(window.ends())) {
            if (windows.size() >= MAX_TRACKED) {
                windows.values().removeIf(w -> !now.isBefore(w.ends()));
                if (windows.size() >= MAX_TRACKED) {
                    throw new TooManyAttemptsException();
                }
            }
            window = new Window(now.plus(length), 0);
        }
        if (window.count() >= max) {
            throw new TooManyAttemptsException();
        }
        windows.put(key, new Window(window.ends(), window.count() + 1));
    }
}
