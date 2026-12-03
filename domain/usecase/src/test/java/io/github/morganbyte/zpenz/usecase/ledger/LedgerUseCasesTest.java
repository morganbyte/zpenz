package io.github.morganbyte.zpenz.usecase.ledger;

import io.github.morganbyte.zpenz.model.ledger.Account;
import io.github.morganbyte.zpenz.model.ledger.AccountId;
import io.github.morganbyte.zpenz.model.ledger.AccountNotFoundException;
import io.github.morganbyte.zpenz.model.ledger.AccountType;
import io.github.morganbyte.zpenz.model.ledger.EntryAlreadyReversedException;
import io.github.morganbyte.zpenz.model.ledger.JournalEntry;
import io.github.morganbyte.zpenz.model.ledger.JournalEntryId;
import io.github.morganbyte.zpenz.model.ledger.JournalEntryNotFoundException;
import io.github.morganbyte.zpenz.model.ledger.OwnerId;
import io.github.morganbyte.zpenz.model.money.Money;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static io.github.morganbyte.zpenz.model.ledger.EntryLine.credit;
import static io.github.morganbyte.zpenz.model.ledger.EntryLine.debit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LedgerUseCasesTest {

    private static final LocalDate DATE = LocalDate.of(2026, 11, 28);

    private static final OwnerId OWNER = OwnerId.random();

    private final InMemoryLedger ledger = new InMemoryLedger();
    private final CreateAccountUseCase createAccount = new CreateAccountUseCase(ledger, ledger, ledger, ledger);
    private final PostJournalEntryUseCase postEntry = new PostJournalEntryUseCase(ledger, ledger, ledger, ledger, ledger);
    private final ReverseJournalEntryUseCase reverseEntry = new ReverseJournalEntryUseCase(ledger, ledger, ledger, ledger);
    private final GetBalanceUseCase getBalance = new GetBalanceUseCase(ledger, ledger);

    private final Account savings = createAccount.create(OWNER, "Cuenta de ahorros", AccountType.ASSET);
    private final Account salary = createAccount.create(OWNER, "Salario", AccountType.INCOME);
    private final Account groceries = createAccount.create(OWNER, "Mercado", AccountType.EXPENSE);

    private JournalEntry payGroceries(String amount) {
        return postEntry.post(OWNER, DATE, "Mercado",
                List.of(debit(groceries.id(), Money.of(amount)), credit(savings.id(), Money.of(amount))));
    }

    @Test
    void createsAccountsWithZeroBalance() {
        assertThat(ledger.accounts).containsKeys(savings.id(), salary.id(), groceries.id());
        assertThat(getBalance.balanceOf(OWNER, savings.id())).isEqualTo(Money.ZERO);
    }

    @Test
    void postsEntriesAndCalculatesBalances() {
        postEntry.post(OWNER, DATE, "Salario",
                List.of(debit(savings.id(), Money.of("4500000")), credit(salary.id(), Money.of("4500000"))));
        payGroceries("250000.50");

        assertThat(getBalance.balanceOf(OWNER, savings.id())).isEqualTo(Money.of("4249999.50"));
        assertThat(getBalance.balanceOf(OWNER, salary.id())).isEqualTo(Money.of("4500000"));
        assertThat(getBalance.balanceOf(OWNER, groceries.id())).isEqualTo(Money.of("250000.50"));
    }

    @Test
    void rejectsAnEntryAgainstAnAccountThatDoesNotExist() {
        AccountId unknown = AccountId.random();

        assertThatThrownBy(() -> postEntry.post(OWNER, DATE, "Mercado",
                List.of(debit(unknown, Money.of("1")), credit(savings.id(), Money.of("1")))))
                .isInstanceOf(AccountNotFoundException.class)
                .hasMessageContaining(unknown.value().toString());
        assertThat(ledger.entries).isEmpty();
    }

    @Test
    void doesNotRecordAnUnbalancedEntry() {
        assertThatIllegalArgumentException().isThrownBy(() -> postEntry.post(OWNER, DATE, "Mercado",
                List.of(debit(groceries.id(), Money.of("2")), credit(savings.id(), Money.of("1")))));
        assertThat(ledger.entries).isEmpty();
    }

    @Test
    void reversesAnEntryAndTheBalanceReturnsToZero() {
        JournalEntry duplicated = payGroceries("250000");

        JournalEntry reversal = reverseEntry.reverse(OWNER, duplicated.id(), DATE, "Reverso: mercado duplicado");

        assertThat(reversal.reversalOf()).contains(duplicated.id());
        assertThat(ledger.entries).containsKeys(duplicated.id(), reversal.id());
        assertThat(getBalance.balanceOf(OWNER, savings.id())).isEqualTo(Money.ZERO);
        assertThat(getBalance.balanceOf(OWNER, groceries.id())).isEqualTo(Money.ZERO);
    }

    @Test
    void anEntryIsReversedOnlyOnce() {
        JournalEntry entry = payGroceries("1000");
        reverseEntry.reverse(OWNER, entry.id(), DATE, "Reverso");

        assertThatThrownBy(() -> reverseEntry.reverse(OWNER, entry.id(), DATE, "Otro reverso"))
                .isInstanceOf(EntryAlreadyReversedException.class);
        assertThat(ledger.entries).hasSize(2);
    }

    @Test
    void aReversalCannotBeReversed() {
        JournalEntry reversal = reverseEntry.reverse(OWNER, payGroceries("1000").id(), DATE, "Reverso");

        assertThatIllegalStateException().isThrownBy(() -> reverseEntry.reverse(OWNER, reversal.id(), DATE, "Reverso del reverso"));
    }

    @Test
    void reportsEntriesAndAccountsThatDoNotExist() {
        JournalEntryId unknownEntry = JournalEntryId.random();
        AccountId unknownAccount = AccountId.random();

        assertThatThrownBy(() -> reverseEntry.reverse(OWNER, unknownEntry, DATE, "Reverso"))
                .isInstanceOf(JournalEntryNotFoundException.class);
        assertThatThrownBy(() -> getBalance.balanceOf(OWNER, unknownAccount))
                .isInstanceOf(AccountNotFoundException.class);
    }
}
