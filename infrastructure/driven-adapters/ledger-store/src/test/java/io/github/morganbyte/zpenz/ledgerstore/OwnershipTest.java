package io.github.morganbyte.zpenz.ledgerstore;

import io.github.morganbyte.zpenz.model.ledger.Account;
import io.github.morganbyte.zpenz.model.ledger.AccountId;
import io.github.morganbyte.zpenz.model.ledger.AccountType;
import io.github.morganbyte.zpenz.model.ledger.IdempotencyKey;
import io.github.morganbyte.zpenz.model.ledger.IdempotentOperation;
import io.github.morganbyte.zpenz.model.ledger.JournalEntry;
import io.github.morganbyte.zpenz.model.ledger.JournalEntryId;
import io.github.morganbyte.zpenz.model.ledger.OwnerId;
import io.github.morganbyte.zpenz.model.ledger.SideTotals;
import io.github.morganbyte.zpenz.model.money.Money;
import io.github.morganbyte.zpenz.model.user.Email;
import io.github.morganbyte.zpenz.model.user.EmailAlreadyRegisteredException;
import io.github.morganbyte.zpenz.model.user.RefreshToken;
import io.github.morganbyte.zpenz.model.user.User;
import io.github.morganbyte.zpenz.model.user.UserId;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

import static io.github.morganbyte.zpenz.model.ledger.EntryLine.credit;
import static io.github.morganbyte.zpenz.model.ledger.EntryLine.debit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Dueños, usuarios y sesiones (ADR-0010), sobre una base que ya tenía datos antes de la V4. */
@Testcontainers
class OwnershipTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    private static final OwnerId LEGACY = new OwnerId(UUID.fromString("00000000-0000-0000-0000-000000000001"));
    private static final LocalDate DATE = LocalDate.of(2026, 11, 28);
    private static final Duration LIFETIME = Duration.ofDays(30);
    private static final UUID OLD_ACCOUNT = UUID.randomUUID();
    private static final UUID OLD_ENTRY = UUID.randomUUID();

    private static JdbcClient jdbc;
    private static TransactionTemplate transaction;
    private static PostgresAccountRepository accounts;
    private static PostgresJournalEntryRepository entries;
    private static PostgresIdempotencyKeyRepository keys;
    private static PostgresUserRepository users;
    private static PostgresSessionRepository sessions;

    @BeforeAll
    static void migrateADatabaseWithData() {
        DriverManagerDataSource dataSource =
                new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        jdbc = JdbcClient.create(dataSource);
        transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        Flyway.configure().dataSource(dataSource).target("3").load().migrate();
        UUID other = UUID.randomUUID();
        transaction.executeWithoutResult(status -> {
            jdbc.sql("INSERT INTO account (id, name, type) VALUES (?, 'Vieja', 'ASSET'), (?, 'Otra', 'EQUITY')")
                    .params(OLD_ACCOUNT, other).update();
            jdbc.sql("INSERT INTO journal_entry (id, entry_date, description) VALUES (?, ?, 'Viejo')")
                    .params(OLD_ENTRY, DATE).update();
            jdbc.sql("INSERT INTO entry_line VALUES (?, 1, ?, 'DEBIT', 100), (?, 2, ?, 'CREDIT', 100)")
                    .params(OLD_ENTRY, OLD_ACCOUNT, OLD_ENTRY, other).update();
            jdbc.sql("INSERT INTO idempotency_key (key, operation, journal_entry_id) VALUES ('vieja', 'TRANSFER', ?)")
                    .params(OLD_ENTRY).update();
        });
        Flyway.configure().dataSource(dataSource).load().migrate();
        accounts = new PostgresAccountRepository(jdbc);
        entries = new PostgresJournalEntryRepository(jdbc, transaction);
        keys = new PostgresIdempotencyKeyRepository(jdbc);
        users = new PostgresUserRepository(jdbc);
        sessions = new PostgresSessionRepository(jdbc, transaction);
    }

    private static OwnerId newOwner() {
        UserId id = UserId.random();
        users.add(new User(id, new Email(id.value() + "@example.com")), "hash");
        return new OwnerId(id.value());
    }

    private static Account newAccount(OwnerId owner, AccountType type) {
        Account account = new Account(AccountId.random(), "Cuenta", type);
        accounts.add(owner, account);
        return account;
    }

    private static JournalEntry entry(Account debited, Account credited) {
        return JournalEntry.post(JournalEntryId.random(), DATE, "Asiento",
                List.of(debit(debited.id(), Money.of("10")), credit(credited.id(), Money.of("10"))));
    }

    @Test
    void theOldDataSurvivesAndBelongsToTheLegacyUser() {
        AccountId account = new AccountId(OLD_ACCOUNT);

        assertThat(accounts.findById(LEGACY, account)).isPresent();
        assertThat(entries.findById(LEGACY, new JournalEntryId(OLD_ENTRY))).isPresent();
        assertThat(entries.totalsFor(LEGACY, account).debits()).isEqualTo(Money.of("100"));
        assertThat(accounts.findById(newOwner(), account)).isEmpty();
        assertThatThrownBy(() -> jdbc.sql("INSERT INTO account (id, name, type) VALUES (?, 'Sin dueño', 'ASSET')")
                .params(UUID.randomUUID()).update()).hasStackTraceContaining("owner_id");
    }

    @Test
    void aRepositoryDoesNotReturnWhatBelongsToAnother() {
        OwnerId ana = newOwner();
        OwnerId luis = newOwner();
        Account savings = newAccount(ana, AccountType.ASSET);
        Account salary = newAccount(ana, AccountType.INCOME);
        JournalEntry entry = entry(savings, salary);
        entries.add(ana, entry);

        assertThat(accounts.findById(luis, savings.id())).isEmpty();
        assertThat(accounts.lockById(luis, savings.id())).isEmpty();
        assertThat(accounts.findAll(luis)).isEmpty();
        assertThat(accounts.findMissing(luis, List.of(savings.id()))).containsExactly(savings.id());
        assertThat(entries.findById(luis, entry.id())).isEmpty();
        assertThat(entries.totalsFor(luis, savings.id())).isEqualTo(SideTotals.NONE);
        assertThat(entries.entriesOf(luis, savings.id(), null, 10).entries()).isEmpty();
        assertThat(entries.entriesOf(ana, savings.id(), null, 10).entries()).containsExactly(entry);
    }

    @Test
    void theDatabaseItselfRejectsMixingOwners() {
        OwnerId ana = newOwner();
        OwnerId luis = newOwner();
        Account anas = newAccount(ana, AccountType.ASSET);
        Account anasSalary = newAccount(ana, AccountType.INCOME);
        Account luiss = newAccount(luis, AccountType.ASSET);
        JournalEntry original = entry(anas, anasSalary);
        entries.add(ana, original);

        assertThatThrownBy(() -> entries.add(ana, entry(anas, luiss))).hasStackTraceContaining("no es del dueño");
        Account luissOther = newAccount(luis, AccountType.INCOME);
        JournalEntry foreignReversal = JournalEntry.restore(JournalEntryId.random(), DATE, "Reverso ajeno",
                entry(luiss, luissOther).lines(), original.id());
        assertThatThrownBy(() -> entries.add(luis, foreignReversal))
                .hasStackTraceContaining("journal_entry_reversal_same_owner");
        assertThatThrownBy(() -> jdbc.sql("UPDATE account SET owner_id = ? WHERE id = ?")
                .params(luis.value(), anas.id().value()).update()).hasStackTraceContaining("no cambia");
    }

    @Test
    void idempotencyKeysExpireAfter30Days() {
        OwnerId ana = newOwner();
        JournalEntry entry = entry(newAccount(ana, AccountType.ASSET), newAccount(ana, AccountType.INCOME));
        entries.add(ana, entry);
        String insert = "INSERT INTO idempotency_key (owner_id, key, operation, %s, created_at) VALUES (?, ?, ?, ?, now() - make_interval(days => ?))";
        Account account = newAccount(ana, AccountType.ASSET);
        jdbc.sql(insert.formatted("journal_entry_id")).params(ana.value(), "vencida", "TRANSFER", entry.id().value(), 31).update();
        jdbc.sql(insert.formatted("account_id")).params(ana.value(), "vigente", "ACCOUNT", account.id().value(), 29).update();

        transaction.executeWithoutResult(status -> {
            assertThat(keys.claim(ana, new IdempotencyKey("vencida"), IdempotentOperation.TRANSFER, entry.id().value())).isEmpty();
            assertThat(keys.claim(ana, new IdempotencyKey("vigente"), IdempotentOperation.ACCOUNT, UUID.randomUUID())).isPresent();
            status.setRollbackOnly();
        });
    }

    @Test
    void emailsAreUnique() {
        Email email = new Email("unico@example.com");
        users.add(new User(UserId.random(), email), "hash");

        assertThatThrownBy(() -> users.add(new User(UserId.random(), email), "hash"))
                .isInstanceOf(EmailAlreadyRegisteredException.class);
        assertThat(users.findByEmail(email).orElseThrow().passwordHash()).isEqualTo("hash");
    }

    @Test
    void reusingARefreshTokenClosesItsSessionOnly() {
        UserId user = new UserId(newOwner().value());
        RefreshToken first = RefreshToken.random();
        RefreshToken second = RefreshToken.random();
        RefreshToken otherSession = RefreshToken.random();
        sessions.open(user, first, LIFETIME);
        sessions.open(user, otherSession, LIFETIME);

        assertThat(sessions.rotate(first, second, LIFETIME)).contains(user);
        assertThat(sessions.rotate(first, RefreshToken.random(), LIFETIME)).isEmpty();
        assertThat(sessions.rotate(second, RefreshToken.random(), LIFETIME)).isEmpty();
        assertThat(sessions.rotate(otherSession, RefreshToken.random(), LIFETIME)).contains(user);
        assertThat(jdbc.sql("SELECT count(*) FROM refresh_token WHERE token_hash = ?")
                .params(first.value()).query(Long.class).single()).isZero();
    }

    @Test
    void expiredAndClosedTokensDoNotServe() {
        UserId user = new UserId(newOwner().value());
        RefreshToken expired = RefreshToken.random();
        RefreshToken closed = RefreshToken.random();
        sessions.open(user, expired, Duration.ofSeconds(-1));
        sessions.open(user, closed, LIFETIME);
        sessions.close(closed);

        assertThat(sessions.rotate(expired, RefreshToken.random(), LIFETIME)).isEmpty();
        assertThat(sessions.rotate(closed, RefreshToken.random(), LIFETIME)).isEmpty();
        assertThat(sessions.rotate(RefreshToken.random(), RefreshToken.random(), LIFETIME)).isEmpty();
    }

    @Test
    void onlyOneOfManySimultaneousRenewalsSucceeds() {
        UserId user = new UserId(newOwner().value());
        RefreshToken token = RefreshToken.random();
        sessions.open(user, token, LIFETIME);

        List<CompletableFuture<Boolean>> attempts = IntStream.range(0, 6)
                .mapToObj(i -> CompletableFuture.supplyAsync(
                        () -> sessions.rotate(token, RefreshToken.random(), LIFETIME).isPresent()))
                .toList();

        assertThat(attempts.stream().map(CompletableFuture::join).filter(ok -> ok)).hasSize(1);
    }
}
