package io.github.morganbyte.zpenz.ledgerstore;

import io.github.morganbyte.zpenz.model.event.EventType;
import io.github.morganbyte.zpenz.model.event.LedgerEvent;
import io.github.morganbyte.zpenz.model.event.gateways.PendingEvents;
import io.github.morganbyte.zpenz.model.ledger.OwnerId;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

@Repository
public class PostgresPendingEvents implements PendingEvents {

    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;

    public PostgresPendingEvents(JdbcClient jdbc, TransactionTemplate transaction) {
        this.jdbc = jdbc;
        this.transaction = transaction;
    }

    /**
     * {@code SKIP LOCKED} evita que dos procesos envíen el mismo evento. Si la aplicación se cae
     * después de enviar y antes de confirmar, el evento se envía otra vez.
     */
    @Override
    public Result relay(int limit, Predicate<LedgerEvent> send) {
        return transaction.execute(status -> {
            jdbc.sql("DELETE FROM outbox WHERE sent_at < now() - INTERVAL '30 days'").update();
            List<LedgerEvent> events = jdbc.sql("""
                            SELECT id, type, owner_id, resource_id, occurred_at
                              FROM outbox
                             WHERE sent_at IS NULL
                             ORDER BY position
                             LIMIT :limit
                               FOR UPDATE SKIP LOCKED""")
                    .param("limit", limit)
                    .query((rs, row) -> new LedgerEvent(
                        rs.getObject("id", UUID.class),
                        EventType.ofKey(rs.getString("type")),
                        new OwnerId(rs.getObject("owner_id", UUID.class)),
                        rs.getObject("resource_id", UUID.class),
                        rs.getObject("occurred_at", OffsetDateTime.class).toInstant()))
                    .list();
            List<UUID> sent = new ArrayList<>();
            boolean failed = false;
            for (LedgerEvent event : events) {
                if (!send.test(event)) {
                    failed = true;
                    break;
                }
                sent.add(event.id());
            }
            if (!sent.isEmpty()) {
                jdbc.sql("UPDATE outbox SET sent_at = now() WHERE id IN (:ids)").param("ids", sent).update();
            }
            return new Result(sent.size(), failed);
        });
    }
}
