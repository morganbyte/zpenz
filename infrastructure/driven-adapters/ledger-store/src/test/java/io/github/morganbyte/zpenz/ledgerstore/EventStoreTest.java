package io.github.morganbyte.zpenz.ledgerstore;

import io.github.morganbyte.zpenz.model.event.EventType;
import io.github.morganbyte.zpenz.model.event.LedgerEvent;
import io.github.morganbyte.zpenz.model.event.gateways.PendingEvents.Result;
import io.github.morganbyte.zpenz.model.ledger.OwnerId;
import io.github.morganbyte.zpenz.model.user.Email;
import io.github.morganbyte.zpenz.model.user.User;
import io.github.morganbyte.zpenz.model.user.UserId;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

/** La tabla de eventos y la actividad contra PostgreSQL real (ADR-0011). */
@Testcontainers
class EventStoreTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    private static final OwnerId ANA = OwnerId.random();
    private static final AtomicInteger SIGNALS = new AtomicInteger();

    private static JdbcClient jdbc;
    private static TransactionTemplate transaction;
    private static PostgresEventOutbox outbox;
    private static PostgresPendingEvents pending;
    private static PostgresActivityRepository activity;

    @BeforeAll
    static void migrate() {
        DriverManagerDataSource dataSource =
                new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        Flyway.configure().dataSource(dataSource).load().migrate();
        jdbc = JdbcClient.create(dataSource);
        transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        outbox = new PostgresEventOutbox(jdbc, SIGNALS::incrementAndGet, new SimpleMeterRegistry());
        pending = new PostgresPendingEvents(jdbc, transaction);
        activity = new PostgresActivityRepository(jdbc);
        new PostgresUserRepository(jdbc).add(new User(new UserId(ANA.value()), new Email("ana@example.com")), "hash");
    }

    @BeforeEach
    void clean() {
        jdbc.sql("TRUNCATE outbox, activity").update();
        SIGNALS.set(0);
    }

    private static LedgerEvent newEvent() {
        return LedgerEvent.now(EventType.ENTRY_POSTED, ANA, UUID.randomUUID());
    }

    private static LedgerEvent added() {
        LedgerEvent event = newEvent();
        transaction.executeWithoutResult(status -> outbox.add(event));
        return event;
    }

    @Test
    void anEventIsStoredAndAnnouncedOnlyIfTheTransactionCommits() {
        added();
        transaction.executeWithoutResult(status -> {
            outbox.add(newEvent());
            status.setRollbackOnly();
        });

        assertThat(SIGNALS).hasValue(1);
        assertThat(jdbc.sql("SELECT count(*) FROM outbox").query(Long.class).single()).isEqualTo(1);
        assertThatIllegalStateException().isThrownBy(() -> outbox.add(newEvent()));
    }

    @Test
    void sendsInOrderAndStopsAtTheFirstFailure() {
        LedgerEvent first = added();
        LedgerEvent second = added();
        LedgerEvent third = added();

        assertThat(pending.relay(10, e -> !e.equals(second))).isEqualTo(new Result(1, true));
        List<LedgerEvent> rest = new ArrayList<>();
        assertThat(pending.relay(10, rest::add)).isEqualTo(new Result(2, false));
        assertThat(rest).containsExactly(second, third).doesNotContain(first);
        assertThat(pending.relay(10, e -> true)).isEqualTo(new Result(0, false));
    }

    @Test
    void twoProcessesDoNotSendTheSameEvent() {
        added();
        pending.relay(10, e -> {
            // Mientras este envía, otro proceso no encuentra nada que enviar.
            assertThat(CompletableFuture.supplyAsync(() -> pending.relay(10, other -> true)).join())
                    .isEqualTo(new Result(0, false));
            return true;
        });
    }

    @Test
    void deletesOldSentEventsButNeverPendingOnes() {
        LedgerEvent sent = added();
        pending.relay(10, e -> true);
        LedgerEvent waiting = added();
        jdbc.sql("UPDATE outbox SET sent_at = now() - INTERVAL '31 days' WHERE id = ?").params(sent.id()).update();
        jdbc.sql("UPDATE outbox SET occurred_at = now() - INTERVAL '90 days' WHERE id = ?").params(waiting.id()).update();

        pending.relay(10, e -> false);

        assertThat(jdbc.sql("SELECT id FROM outbox").query(UUID.class).list()).containsExactly(waiting.id());
    }

    @Test
    void activityIgnoresRepeatedEventsAndForgetsOldOnes() {
        LedgerEvent event = newEvent();
        LedgerEvent old = new LedgerEvent(UUID.randomUUID(), EventType.ACCOUNT_CREATED, ANA, UUID.randomUUID(),
                Instant.now().minus(Duration.ofDays(31)));
        activity.record(old);
        activity.record(event);
        activity.record(event);

        assertThat(activity.latest(ANA, 10)).containsExactly(event);
        assertThat(activity.latest(OwnerId.random(), 10)).isEmpty();
    }
}
