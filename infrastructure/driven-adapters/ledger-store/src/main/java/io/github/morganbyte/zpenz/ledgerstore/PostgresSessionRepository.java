package io.github.morganbyte.zpenz.ledgerstore;

import io.github.morganbyte.zpenz.model.user.RefreshToken;
import io.github.morganbyte.zpenz.model.user.UserId;
import io.github.morganbyte.zpenz.model.user.gateways.SessionRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

@Repository
public class PostgresSessionRepository implements SessionRepository {

    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;

    public PostgresSessionRepository(JdbcClient jdbc, TransactionTemplate transaction) {
        this.jdbc = jdbc;
        this.transaction = transaction;
    }

    @Override
    public void open(UserId user, RefreshToken token, Duration lifetime) {
        transaction.executeWithoutResult(status -> {
            // Las sesiones con todos sus tokens vencidos ya no sirven: se borran al volver a entrar.
            jdbc.sql("""
                            DELETE FROM auth_session s
                             WHERE s.user_id = :user
                               AND NOT EXISTS (SELECT 1 FROM refresh_token t
                                                WHERE t.session_id = s.id AND t.expires_at > now())""")
                    .param("user", user.value())
                    .update();
            UUID session = UUID.randomUUID();
            jdbc.sql("INSERT INTO auth_session (id, user_id) VALUES (:id, :user)")
                    .param("id", session)
                    .param("user", user.value())
                    .update();
            insert(session, token, lifetime);
        });
    }

    private record Stored(UUID session, UUID user, boolean used, boolean alive) {
    }

    /**
     * El bloqueo de la fila hace que el segundo de dos cambios simultáneos espere y encuentre el
     * token usado. El cierre de la sesión se confirma: por eso devuelve vacío y no lanza.
     */
    @Override
    public Optional<UserId> rotate(RefreshToken current, RefreshToken next, Duration lifetime) {
        return transaction.execute(status -> {
            Optional<Stored> found = jdbc.sql("""
                            SELECT s.id, s.user_id, t.used_at IS NOT NULL AS used,
                                   t.expires_at > now() AND s.revoked_at IS NULL AS alive
                              FROM refresh_token t JOIN auth_session s ON s.id = t.session_id
                             WHERE t.token_hash = :hash
                               FOR UPDATE""")
                    .param("hash", current.hash())
                    .query((rs, row) -> new Stored(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class),
                            rs.getBoolean("used"), rs.getBoolean("alive")))
                    .optional();
            if (found.isEmpty()) {
                return Optional.<UserId>empty();
            }
            Stored stored = found.get();
            if (stored.used()) {
                revoke(stored.session());
                return Optional.<UserId>empty();
            }
            if (!stored.alive()) {
                return Optional.<UserId>empty();
            }
            jdbc.sql("UPDATE refresh_token SET used_at = now() WHERE token_hash = :hash")
                    .param("hash", current.hash())
                    .update();
            insert(stored.session(), next, lifetime);
            return Optional.of(new UserId(stored.user()));
        });
    }

    @Override
    public void close(RefreshToken token) {
        jdbc.sql("SELECT session_id FROM refresh_token WHERE token_hash = :hash")
                .param("hash", token.hash())
                .query(UUID.class)
                .optional()
                .ifPresent(this::revoke);
    }

    private void revoke(UUID session) {
        jdbc.sql("UPDATE auth_session SET revoked_at = now() WHERE id = :id AND revoked_at IS NULL")
                .param("id", session)
                .update();
    }

    private void insert(UUID session, RefreshToken token, Duration lifetime) {
        jdbc.sql("""
                        INSERT INTO refresh_token (token_hash, session_id, expires_at)
                        VALUES (:hash, :session, now() + make_interval(secs => :seconds))""")
                .param("hash", token.hash())
                .param("session", session)
                .param("seconds", lifetime.toSeconds())
                .update();
    }
}
