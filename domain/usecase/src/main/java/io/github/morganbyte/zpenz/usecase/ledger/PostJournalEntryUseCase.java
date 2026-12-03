package io.github.morganbyte.zpenz.usecase.ledger;

import io.github.morganbyte.zpenz.model.event.EventType;
import io.github.morganbyte.zpenz.model.event.LedgerEvent;
import io.github.morganbyte.zpenz.model.event.gateways.EventOutbox;
import io.github.morganbyte.zpenz.model.ledger.AccountId;
import io.github.morganbyte.zpenz.model.ledger.AccountNotFoundException;
import io.github.morganbyte.zpenz.model.ledger.EntryLine;
import io.github.morganbyte.zpenz.model.ledger.IdempotencyKey;
import io.github.morganbyte.zpenz.model.ledger.IdempotencyKeyReusedException;
import io.github.morganbyte.zpenz.model.ledger.IdempotentOperation;
import io.github.morganbyte.zpenz.model.ledger.JournalEntry;
import io.github.morganbyte.zpenz.model.ledger.JournalEntryId;
import io.github.morganbyte.zpenz.model.ledger.OwnerId;
import io.github.morganbyte.zpenz.model.ledger.gateways.AccountRepository;
import io.github.morganbyte.zpenz.model.ledger.gateways.IdempotencyKeyRepository;
import io.github.morganbyte.zpenz.model.ledger.gateways.JournalEntryRepository;
import io.github.morganbyte.zpenz.model.ledger.gateways.Transactions;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** Registra un asiento entre cuentas existentes. */
public class PostJournalEntryUseCase {

    private final AccountRepository accounts;
    private final JournalEntryRepository entries;
    private final Transactions transactions;
    private final IdempotentRunner idempotent;
    private final EventOutbox outbox;

    public PostJournalEntryUseCase(AccountRepository accounts, JournalEntryRepository entries,
                                   IdempotencyKeyRepository keys, Transactions transactions, EventOutbox outbox) {
        this.accounts = Objects.requireNonNull(accounts);
        this.entries = Objects.requireNonNull(entries);
        this.transactions = Objects.requireNonNull(transactions);
        this.idempotent = new IdempotentRunner(keys, transactions);
        this.outbox = Objects.requireNonNull(outbox);
    }

    /**
     * @throws AccountNotFoundException si alguna línea apunta a una cuenta que no existe
     * @throws IllegalArgumentException si el asiento no cuadra o le falta un dato
     */
    public JournalEntry post(OwnerId owner, LocalDate date, String description, List<EntryLine> lines) {
        JournalEntry entry = JournalEntry.post(JournalEntryId.random(), date, description, lines);
        return transactions.inTransaction(() -> record(owner, entry));
    }

    /**
     * Registra el asiento una sola vez por clave (ADR-0009). Repetir la petición devuelve el
     * mismo asiento.
     *
     * @throws AccountNotFoundException si alguna línea apunta a una cuenta que no existe
     * @throws IllegalArgumentException si el asiento no cuadra o le falta un dato
     * @throws IdempotencyKeyReusedException si la clave ya se usó para otra petición
     */
    public Idempotent<JournalEntry> post(OwnerId owner, IdempotencyKey key, LocalDate date, String description, List<EntryLine> lines) {
        JournalEntry entry = JournalEntry.post(JournalEntryId.random(), date, description, lines);
        return idempotent.run(owner, key, IdempotentOperation.JOURNAL_ENTRY, entry.id().value(),
                () -> record(owner, entry),
                id -> entries.findById(owner, new JournalEntryId(id)).orElseThrow(() -> IdempotentRunner.dangling(key, id)),
                entry::sameContentAs);
    }

    private JournalEntry record(OwnerId owner, JournalEntry entry) {
        Set<AccountId> referenced = entry.lines().stream().map(EntryLine::accountId).collect(Collectors.toSet());
        accounts.findMissing(owner, referenced).stream().findFirst().ifPresent(missing -> {
            throw new AccountNotFoundException(missing);
        });
        entries.add(owner, entry);
        outbox.add(LedgerEvent.now(EventType.ENTRY_POSTED, owner, entry.id().value()));
        return entry;
    }
}
