package io.github.morganbyte.zpenz.usecase.ledger;

import io.github.morganbyte.zpenz.model.event.LedgerEvent;
import io.github.morganbyte.zpenz.model.event.gateways.EventOutbox;
import io.github.morganbyte.zpenz.model.ledger.Account;
import io.github.morganbyte.zpenz.model.ledger.AccountId;
import io.github.morganbyte.zpenz.model.ledger.EntryAlreadyReversedException;
import io.github.morganbyte.zpenz.model.ledger.EntryLine;
import io.github.morganbyte.zpenz.model.ledger.EntryPage;
import io.github.morganbyte.zpenz.model.ledger.IdempotencyKey;
import io.github.morganbyte.zpenz.model.ledger.IdempotentOperation;
import io.github.morganbyte.zpenz.model.ledger.JournalEntry;
import io.github.morganbyte.zpenz.model.ledger.JournalEntryId;
import io.github.morganbyte.zpenz.model.ledger.OwnerId;
import io.github.morganbyte.zpenz.model.ledger.Side;
import io.github.morganbyte.zpenz.model.ledger.SideTotals;
import io.github.morganbyte.zpenz.model.ledger.gateways.AccountRepository;
import io.github.morganbyte.zpenz.model.ledger.gateways.IdempotencyKeyRepository;
import io.github.morganbyte.zpenz.model.ledger.gateways.JournalEntryRepository;
import io.github.morganbyte.zpenz.model.ledger.gateways.Transactions;
import io.github.morganbyte.zpenz.model.money.Money;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Implementación en memoria de los puertos, solo para probar los casos de uso en un hilo. Una
 * transacción que lanza una excepción deshace lo que agregó, como en la base.
 */
class InMemoryLedger implements AccountRepository, JournalEntryRepository, IdempotencyKeyRepository, Transactions, EventOutbox {

    final Map<AccountId, Account> accounts = new LinkedHashMap<>();
    final Map<JournalEntryId, JournalEntry> entries = new LinkedHashMap<>();
    final Map<AccountId, OwnerId> accountOwners = new LinkedHashMap<>();
    final Map<JournalEntryId, OwnerId> entryOwners = new LinkedHashMap<>();
    final Map<OwnedKey, Claim> keys = new LinkedHashMap<>();
    final List<LedgerEvent> events = new ArrayList<>();
    int transactionsStarted;

    record OwnedKey(OwnerId owner, IdempotencyKey key) {
    }

    @Override
    public <T> T inTransaction(Supplier<T> work) {
        transactionsStarted++;
        Map<AccountId, Account> accountsBefore = new LinkedHashMap<>(accounts);
        Map<JournalEntryId, JournalEntry> entriesBefore = new LinkedHashMap<>(entries);
        Map<OwnedKey, Claim> keysBefore = new LinkedHashMap<>(keys);
        List<LedgerEvent> eventsBefore = List.copyOf(events);
        try {
            return work.get();
        } catch (RuntimeException e) {
            accounts.clear();
            accounts.putAll(accountsBefore);
            entries.clear();
            entries.putAll(entriesBefore);
            keys.clear();
            keys.putAll(keysBefore);
            events.clear();
            events.addAll(eventsBefore);
            throw e;
        }
    }

    @Override
    public void add(LedgerEvent event) {
        events.add(event);
    }

    @Override
    public Optional<Claim> claim(OwnerId owner, IdempotencyKey key, IdempotentOperation operation, UUID resourceId) {
        return Optional.ofNullable(keys.putIfAbsent(new OwnedKey(owner, key), new Claim(operation, resourceId)));
    }

    @Override
    public List<Account> findAll(OwnerId owner) {
        return accounts.values().stream().filter(a -> owner.equals(accountOwners.get(a.id()))).toList();
    }

    /** El cursor es la posición en la lista ordenada: basta para probar los casos de uso. */
    @Override
    public EntryPage entriesOf(OwnerId owner, AccountId accountId, String after, int limit) {
        List<JournalEntry> all = new ArrayList<>(entries.values().stream()
                .filter(e -> owner.equals(entryOwners.get(e.id())))
                .filter(e -> e.lines().stream().anyMatch(l -> l.accountId().equals(accountId)))
                .toList());
        java.util.Collections.reverse(all);
        all.sort(Comparator.comparing(JournalEntry::date).reversed());
        int from = after == null ? 0 : Integer.parseInt(after);
        int to = Math.min(all.size(), from + limit);
        return new EntryPage(all.subList(from, to), to < all.size() ? Optional.of(String.valueOf(to)) : Optional.empty());
    }

    @Override
    public Optional<Account> lockById(OwnerId owner, AccountId id) {
        return findById(owner, id);
    }

    @Override
    public void add(OwnerId owner, Account account) {
        accountOwners.put(account.id(), owner);
        if (accounts.putIfAbsent(account.id(), account) != null) {
            throw new IllegalStateException("Cuenta duplicada");
        }
    }

    @Override
    public Optional<Account> findById(OwnerId owner, AccountId id) {
        return Optional.ofNullable(accounts.get(id)).filter(a -> owner.equals(accountOwners.get(id)));
    }

    @Override
    public Set<AccountId> findMissing(OwnerId owner, Collection<AccountId> ids) {
        return ids.stream().filter(id -> findById(owner, id).isEmpty()).collect(Collectors.toSet());
    }

    @Override
    public void add(OwnerId owner, JournalEntry entry) {
        entry.reversalOf().filter(id -> isReversed(owner, id)).ifPresent(original -> {
            throw new EntryAlreadyReversedException(original);
        });
        entryOwners.put(entry.id(), owner);
        if (entries.putIfAbsent(entry.id(), entry) != null) {
            throw new IllegalStateException("Asiento duplicado");
        }
    }

    @Override
    public Optional<JournalEntry> findById(OwnerId owner, JournalEntryId id) {
        return Optional.ofNullable(entries.get(id)).filter(e -> owner.equals(entryOwners.get(id)));
    }

    @Override
    public boolean isReversed(OwnerId owner, JournalEntryId id) {
        return entries.values().stream().anyMatch(e -> e.reversalOf().filter(id::equals).isPresent());
    }

    @Override
    public SideTotals totalsFor(OwnerId owner, AccountId accountId) {
        Money debits = Money.ZERO;
        Money credits = Money.ZERO;
        for (JournalEntry entry : entries.values()) {
            for (EntryLine line : entry.lines()) {
                if (line.accountId().equals(accountId)) {
                    if (line.side() == Side.DEBIT) {
                        debits = debits.plus(line.amount());
                    } else {
                        credits = credits.plus(line.amount());
                    }
                }
            }
        }
        return new SideTotals(debits, credits);
    }
}
