package io.github.morganbyte.zpenz.ledgerstore;

import io.github.morganbyte.zpenz.model.ledger.Account;
import io.github.morganbyte.zpenz.model.ledger.AccountId;
import io.github.morganbyte.zpenz.model.ledger.AccountType;
import io.github.morganbyte.zpenz.model.ledger.OwnerId;
import io.github.morganbyte.zpenz.model.ledger.gateways.AccountRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Repository
public class PostgresAccountRepository implements AccountRepository {

    private final JdbcClient jdbc;

    public PostgresAccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void add(OwnerId owner, Account account) {
        jdbc.sql("INSERT INTO account (id, owner_id, name, type) VALUES (:id, :owner, :name, :type)")
                .param("owner", owner.value())
                .param("id", account.id().value())
                .param("name", account.name())
                .param("type", account.type().name())
                .update();
    }

    @Override
    public Optional<Account> findById(OwnerId owner, AccountId id) {
        return jdbc.sql("SELECT id, name, type FROM account WHERE id = :id AND owner_id = :owner")
                .param("owner", owner.value())
                .param("id", id.value())
                .query(PostgresAccountRepository::toAccount)
                .optional();
    }

    @Override
    public List<Account> findAll(OwnerId owner) {
        return jdbc.sql("SELECT id, name, type FROM account WHERE owner_id = :owner ORDER BY created_at, id")
                .param("owner", owner.value())
                .query(PostgresAccountRepository::toAccount)
                .list();
    }

    private static Account toAccount(ResultSet rs, int row) throws SQLException {
        return new Account(
                new AccountId(rs.getObject("id", UUID.class)),
                rs.getString("name"),
                AccountType.valueOf(rs.getString("type")));
    }

    /**
     * {@code FOR NO KEY UPDATE} y no {@code FOR UPDATE}: insertar una línea que referencia la
     * cuenta toma {@code FOR KEY SHARE} por la clave foránea, que choca con {@code FOR UPDATE}
     * pero no con este bloqueo (ADR-0008).
     */
    @Override
    public Optional<Account> lockById(OwnerId owner, AccountId id) {
        return jdbc.sql("SELECT id, name, type FROM account WHERE id = :id AND owner_id = :owner FOR NO KEY UPDATE")
                .param("owner", owner.value())
                .param("id", id.value())
                .query(PostgresAccountRepository::toAccount)
                .optional();
    }

    @Override
    public Set<AccountId> findMissing(OwnerId owner, Collection<AccountId> ids) {
        if (ids.isEmpty()) {
            return Set.of();
        }
        List<UUID> wanted = ids.stream().map(AccountId::value).distinct().toList();
        List<UUID> found = jdbc.sql("SELECT id FROM account WHERE id IN (:ids) AND owner_id = :owner")
                .param("owner", owner.value())
                .param("ids", wanted)
                .query(UUID.class)
                .list();
        Set<AccountId> missing = new HashSet<>();
        for (UUID id : wanted) {
            if (!found.contains(id)) {
                missing.add(new AccountId(id));
            }
        }
        return missing;
    }
}
