package io.github.morganbyte.zpenz;

import io.github.morganbyte.zpenz.model.ledger.Account;
import io.github.morganbyte.zpenz.model.ledger.AccountType;
import io.github.morganbyte.zpenz.model.ledger.EntryAlreadyReversedException;
import io.github.morganbyte.zpenz.model.ledger.JournalEntry;
import io.github.morganbyte.zpenz.model.ledger.OwnerId;
import io.github.morganbyte.zpenz.model.money.Money;
import io.github.morganbyte.zpenz.model.user.Email;
import io.github.morganbyte.zpenz.model.user.Password;
import io.github.morganbyte.zpenz.usecase.ledger.CreateAccountUseCase;
import io.github.morganbyte.zpenz.usecase.ledger.GetBalanceUseCase;
import io.github.morganbyte.zpenz.usecase.ledger.PostJournalEntryUseCase;
import io.github.morganbyte.zpenz.usecase.ledger.ReverseJournalEntryUseCase;
import io.github.morganbyte.zpenz.usecase.user.RegisterUserUseCase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.time.LocalDate;
import java.util.List;

import static io.github.morganbyte.zpenz.model.ledger.EntryLine.credit;
import static io.github.morganbyte.zpenz.model.ledger.EntryLine.debit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Los casos de uso tal como los registra Spring, contra PostgreSQL con las migraciones de
 * Flyway aplicadas al arrancar.
 */
@SpringBootTest
@Import({PostgresTestConfiguration.class, RabbitTestConfiguration.class})
class LedgerEndToEndTest {

    private static final LocalDate DATE = LocalDate.of(2026, 11, 28);

    @Autowired
    private CreateAccountUseCase createAccount;
    @Autowired
    private PostJournalEntryUseCase postEntry;
    @Autowired
    private ReverseJournalEntryUseCase reverseEntry;
    @Autowired
    private GetBalanceUseCase getBalance;

    @Autowired
    private RegisterUserUseCase registerUser;

    @Test
    void recordsAMonthAndCalculatesBalancesFromTheDatabase() {
        OwnerId owner = new OwnerId(registerUser.register(
                new Email("ledger@example.com"), new Password("una clave larga")).id().value());
        Account savings = createAccount.create(owner, "Cuenta de ahorros", AccountType.ASSET);
        Account card = createAccount.create(owner, "Tarjeta de crédito", AccountType.LIABILITY);
        Account salary = createAccount.create(owner, "Salario", AccountType.INCOME);
        Account groceries = createAccount.create(owner, "Mercado", AccountType.EXPENSE);

        postEntry.post(owner, DATE, "Salario", List.of(
                debit(savings.id(), Money.of("4500000")), credit(salary.id(), Money.of("4500000"))));
        postEntry.post(owner, DATE, "Mercado con tarjeta", List.of(
                debit(groceries.id(), Money.of("120000")), credit(card.id(), Money.of("120000"))));
        JournalEntry duplicated = postEntry.post(owner, DATE, "Mercado con débito", List.of(
                debit(groceries.id(), Money.of("250000.50")), credit(savings.id(), Money.of("250000.50"))));
        reverseEntry.reverse(owner, duplicated.id(), DATE.plusDays(1), "Reverso: mercado duplicado");

        assertThat(getBalance.balanceOf(owner, savings.id())).isEqualTo(Money.of("4500000"));
        assertThat(getBalance.balanceOf(owner, card.id())).isEqualTo(Money.of("120000"));
        assertThat(getBalance.balanceOf(owner, salary.id())).isEqualTo(Money.of("4500000"));
        assertThat(getBalance.balanceOf(owner, groceries.id())).isEqualTo(Money.of("120000"));
        assertThatThrownBy(() -> reverseEntry.reverse(owner, duplicated.id(), DATE.plusDays(1), "Otra vez"))
                .isInstanceOf(EntryAlreadyReversedException.class);
    }
}
