package io.github.morganbyte.zpenz.usecase.ledger;

import io.github.morganbyte.zpenz.model.event.EventType;
import io.github.morganbyte.zpenz.model.event.LedgerEvent;
import io.github.morganbyte.zpenz.model.event.gateways.EventOutbox;
import io.github.morganbyte.zpenz.model.ledger.Account;
import io.github.morganbyte.zpenz.model.ledger.AccountId;
import io.github.morganbyte.zpenz.model.ledger.AccountType;
import io.github.morganbyte.zpenz.model.ledger.IdempotencyKey;
import io.github.morganbyte.zpenz.model.ledger.IdempotencyKeyReusedException;
import io.github.morganbyte.zpenz.model.ledger.IdempotentOperation;
import io.github.morganbyte.zpenz.model.ledger.OwnerId;
import io.github.morganbyte.zpenz.model.ledger.gateways.AccountRepository;
import io.github.morganbyte.zpenz.model.ledger.gateways.IdempotencyKeyRepository;
import io.github.morganbyte.zpenz.model.ledger.gateways.Transactions;

import java.util.Objects;

/** Abre una cuenta nueva. Toda cuenta empieza con saldo cero: no hay saldo que guardar. */
public class CreateAccountUseCase {

    private final AccountRepository accounts;
    private final Transactions transactions;
    private final IdempotentRunner idempotent;
    private final EventOutbox outbox;

    public CreateAccountUseCase(AccountRepository accounts, IdempotencyKeyRepository keys, Transactions transactions, EventOutbox outbox) {
        this.accounts = Objects.requireNonNull(accounts);
        this.transactions = Objects.requireNonNull(transactions);
        this.idempotent = new IdempotentRunner(keys, transactions);
        this.outbox = Objects.requireNonNull(outbox);
    }

    public Account create(OwnerId owner, String name, AccountType type) {
        Account account = new Account(AccountId.random(), name, type);
        return transactions.inTransaction(() -> record(owner, account));
    }

    /**
     * Crea la cuenta una sola vez por clave (ADR-0009). Repetir la petición devuelve la misma cuenta.
     *
     * @throws IdempotencyKeyReusedException si la clave ya se usó para otra petición
     */
    public Idempotent<Account> create(OwnerId owner, IdempotencyKey key, String name, AccountType type) {
        Account account = new Account(AccountId.random(), name, type);
        return idempotent.run(owner, key, IdempotentOperation.ACCOUNT, account.id().value(),
                () -> record(owner, account),
                id -> accounts.findById(owner, new AccountId(id)).orElseThrow(() -> IdempotentRunner.dangling(key, id)),
                stored -> stored.name().equals(account.name()) && stored.type() == account.type());
    }

    private Account record(OwnerId owner, Account account) {
        accounts.add(owner, account);
        outbox.add(LedgerEvent.now(EventType.ACCOUNT_CREATED, owner, account.id().value()));
        return account;
    }
}
