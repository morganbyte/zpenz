package io.github.morganbyte.zpenz.model.ledger.gateways;

import io.github.morganbyte.zpenz.model.ledger.Account;
import io.github.morganbyte.zpenz.model.ledger.AccountId;
import io.github.morganbyte.zpenz.model.ledger.OwnerId;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Puerto de las cuentas del libro. Una cuenta de otro dueño es como si no existiera (ADR-0010). */
public interface AccountRepository {

    /** Registra una cuenta nueva. */
    void add(OwnerId owner, Account account);

    Optional<Account> findById(OwnerId owner, AccountId id);

    /** Todas las cuentas del dueño, en el orden en que se crearon. */
    List<Account> findAll(OwnerId owner);

    /**
     * Lee la cuenta y la bloquea hasta el final de la transacción: otra transacción que pida
     * el mismo bloqueo espera (ADR-0008). Solo tiene sentido dentro de
     * {@link Transactions#inTransaction}.
     */
    Optional<Account> lockById(OwnerId owner, AccountId id);

    /** De los identificadores dados, los que no corresponden a ninguna cuenta del dueño. */
    Set<AccountId> findMissing(OwnerId owner, Collection<AccountId> ids);
}
