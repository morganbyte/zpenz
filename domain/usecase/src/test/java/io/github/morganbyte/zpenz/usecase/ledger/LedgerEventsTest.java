package io.github.morganbyte.zpenz.usecase.ledger;

import io.github.morganbyte.zpenz.model.event.EventType;
import io.github.morganbyte.zpenz.model.event.LedgerEvent;
import io.github.morganbyte.zpenz.model.ledger.Account;
import io.github.morganbyte.zpenz.model.ledger.AccountType;
import io.github.morganbyte.zpenz.model.ledger.IdempotencyKey;
import io.github.morganbyte.zpenz.model.ledger.InsufficientFundsException;
import io.github.morganbyte.zpenz.model.ledger.JournalEntry;
import io.github.morganbyte.zpenz.model.ledger.OwnerId;
import io.github.morganbyte.zpenz.model.ledger.Transfer;
import io.github.morganbyte.zpenz.model.money.Money;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Cada operación deja su evento, una sola vez y solo si se registra (ADR-0011). */
class LedgerEventsTest {

    private static final OwnerId OWNER = OwnerId.random();
    private static final LocalDate DATE = LocalDate.of(2026, 12, 3);

    private final InMemoryLedger ledger = new InMemoryLedger();
    private final CreateAccountUseCase createAccount = new CreateAccountUseCase(ledger, ledger, ledger, ledger);
    private final TransferUseCase transfers = new TransferUseCase(ledger, ledger, ledger, ledger, ledger);
    private final ReverseJournalEntryUseCase reverseEntry = new ReverseJournalEntryUseCase(ledger, ledger, ledger, ledger);

    private final Account card = createAccount.create(OWNER, "Tarjeta", AccountType.LIABILITY);
    private final Account cash = createAccount.create(OWNER, "Efectivo", AccountType.ASSET);

    private Transfer transfer(Account from, Account to) {
        return new Transfer(from.id(), to.id(), Money.of("10"), DATE, "Avance");
    }

    @Test
    void eachOperationLeavesOneEvent() {
        IdempotencyKey key = new IdempotencyKey("k1");
        JournalEntry entry = transfers.transfer(OWNER, key, transfer(card, cash)).value();
        transfers.transfer(OWNER, key, transfer(card, cash));
        JournalEntry reversal = reverseEntry.reverse(OWNER, new IdempotencyKey("k2"), entry.id(), DATE, "Reverso").value();

        assertThat(ledger.events).extracting(LedgerEvent::type).containsExactly(EventType.ACCOUNT_CREATED,
                EventType.ACCOUNT_CREATED, EventType.ENTRY_POSTED, EventType.ENTRY_REVERSED);
        assertThat(ledger.events).extracting(LedgerEvent::resourceId).containsExactly(card.id().value(),
                cash.id().value(), entry.id().value(), reversal.id().value());
        assertThat(ledger.events).allSatisfy(e -> assertThat(e.owner()).isEqualTo(OWNER));
    }

    @Test
    void aRejectedOperationLeavesNoEvent() {
        int before = ledger.events.size();

        assertThatThrownBy(() -> transfers.transfer(OWNER, new IdempotencyKey("k"), transfer(cash, card)))
                .isInstanceOf(InsufficientFundsException.class);
        assertThat(ledger.events).hasSize(before);
    }
}
