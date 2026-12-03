package io.github.morganbyte.zpenz.ledgerstore;

import io.github.morganbyte.zpenz.model.user.Email;
import io.github.morganbyte.zpenz.model.user.EmailAlreadyRegisteredException;
import io.github.morganbyte.zpenz.model.user.User;
import io.github.morganbyte.zpenz.model.user.UserId;
import io.github.morganbyte.zpenz.model.user.gateways.UserRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class PostgresUserRepository implements UserRepository {

    private final JdbcClient jdbc;

    public PostgresUserRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void add(User user, String passwordHash) {
        int added = jdbc.sql("""
                        INSERT INTO app_user (id, email, password_hash) VALUES (:id, :email, :hash)
                        ON CONFLICT (email) DO NOTHING""")
                .param("id", user.id().value())
                .param("email", user.email().value())
                .param("hash", passwordHash)
                .update();
        if (added == 0) {
            throw new EmailAlreadyRegisteredException();
        }
    }

    @Override
    public Optional<Credentials> findByEmail(Email email) {
        return jdbc.sql("SELECT id, email, password_hash FROM app_user WHERE email = :email")
                .param("email", email.value())
                .query((rs, row) -> new Credentials(
                        new User(new UserId(rs.getObject("id", UUID.class)), new Email(rs.getString("email"))),
                        rs.getString("password_hash")))
                .optional();
    }
}
