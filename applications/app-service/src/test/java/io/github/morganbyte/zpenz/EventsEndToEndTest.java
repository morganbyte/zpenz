package io.github.morganbyte.zpenz;

import io.github.morganbyte.zpenz.model.event.EventType;
import io.github.morganbyte.zpenz.model.event.LedgerEvent;
import io.github.morganbyte.zpenz.model.ledger.Account;
import io.github.morganbyte.zpenz.model.ledger.AccountType;
import io.github.morganbyte.zpenz.model.ledger.IdempotencyKey;
import io.github.morganbyte.zpenz.model.ledger.OwnerId;
import io.github.morganbyte.zpenz.model.ledger.Transfer;
import io.github.morganbyte.zpenz.model.money.Money;
import io.github.morganbyte.zpenz.model.user.Email;
import io.github.morganbyte.zpenz.model.user.Password;
import io.github.morganbyte.zpenz.usecase.event.ActivityUseCase;
import io.github.morganbyte.zpenz.usecase.ledger.CreateAccountUseCase;
import io.github.morganbyte.zpenz.usecase.ledger.TransferUseCase;
import io.github.morganbyte.zpenz.usecase.user.RegisterUserUseCase;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/** El recorrido completo de un evento: libro, outbox, RabbitMQ y actividad (ADR-0011). */
@SpringBootTest
@Import({PostgresTestConfiguration.class, RabbitTestConfiguration.class})
class EventsEndToEndTest {

    @Autowired
    private RegisterUserUseCase registerUser;
    @Autowired
    private CreateAccountUseCase createAccount;
    @Autowired
    private TransferUseCase transfers;
    @Autowired
    private ActivityUseCase activity;
    @Autowired
    private RabbitTemplate rabbit;

    private OwnerId newOwner() {
        return new OwnerId(registerUser.register(new Email(UUID.randomUUID() + "@example.com"),
                new Password("una clave bien larga")).id().value());
    }

    private static <T> T await(Supplier<T> read, java.util.function.Predicate<T> ready) {
        long end = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        T value = read.get();
        while (!ready.test(value) && System.nanoTime() < end) {
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
            value = read.get();
        }
        return value;
    }

    @Test
    void whatHappensInTheLedgerReachesTheActivityOfItsOwnerOnce() {
        OwnerId ana = newOwner();
        OwnerId luis = newOwner();
        Account card = createAccount.create(ana, "Tarjeta", AccountType.LIABILITY);
        Account cash = createAccount.create(ana, "Efectivo", AccountType.ASSET);
        IdempotencyKey key = new IdempotencyKey(UUID.randomUUID().toString());
        Transfer transfer = new Transfer(card.id(), cash.id(), Money.of("10"), LocalDate.of(2026, 12, 3), "Avance secreto");
        UUID entry = transfers.transfer(ana, key, transfer).value().id().value();
        transfers.transfer(ana, key, transfer);

        List<LedgerEvent> seen = await(() -> activity.latest(ana, 50), list -> list.size() >= 3);

        assertThat(seen).extracting(LedgerEvent::type).containsExactlyInAnyOrder(
                EventType.ACCOUNT_CREATED, EventType.ACCOUNT_CREATED, EventType.ENTRY_POSTED);
        assertThat(seen).extracting(LedgerEvent::resourceId).contains(entry);
        assertThat(activity.latest(luis, 50)).isEmpty();
    }

    @Test
    void theMessageCarriesNoPrivateData() {
        rabbit.execute(channel -> {
            channel.queueDeclare("espia", true, false, false, null);
            channel.queueBind("espia", "zpenz.events", "account.created");
            return null;
        });
        OwnerId ana = newOwner();
        Account account = createAccount.create(ana, "Nombre privado", AccountType.ASSET);

        Message message = await(() -> rabbit.receive("espia"), m -> m != null);

        assertThat(new String(message.getBody())).contains(account.id().value().toString(), "\"account.created\"")
                .doesNotContain("Nombre privado", "@example.com");
        rabbit.execute(channel -> channel.queueDelete("espia"));
    }

    @Test
    void anUnreadableMessageEndsInTheFailedQueueAndTheRestContinue() {
        rabbit.convertAndSend("zpenz.events", "account.created", "esto no es un evento");

        OwnerId ana = newOwner();
        createAccount.create(ana, "Efectivo", AccountType.ASSET);
        assertThat(await(() -> activity.latest(ana, 10), list -> !list.isEmpty())).hasSize(1);
        assertThat(await(() -> rabbit.receive("zpenz.activity.failed"), m -> m != null)).isNotNull();
    }
}
