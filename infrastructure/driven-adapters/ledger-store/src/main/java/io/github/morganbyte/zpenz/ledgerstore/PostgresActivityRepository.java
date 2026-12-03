package io.github.morganbyte.zpenz.ledgerstore;

import io.github.morganbyte.zpenz.model.event.EventType;
import io.github.morganbyte.zpenz.model.event.LedgerEvent;
import io.github.morganbyte.zpenz.model.event.gateways.ActivityRepository;
import io.github.morganbyte.zpenz.model.ledger.OwnerId;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@Repository
public class PostgresActivityRepository implements ActivityRepository {

    private final JdbcClient jdbc;

    public PostgresActivityRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void record(LedgerEvent event) {
        jdbc.sql("DELETE FROM activity WHERE occurred_at < now() - INTERVAL '30 days'").update();
        jdbc.sql("""
                        INSERT INTO activity (event_id, type, owner_id, resource_id, occurred_at)
                        VALUES (:id, :type, :owner, :resource, :at)
                        ON CONFLICT (event_id) DO NOTHING""")
                .param("id", event.id())
                .param("type", event.type().key())
                .param("owner", event.owner().value())
                .param("resource", event.resourceId())
                .param("at", event.occurredAt().atOffset(ZoneOffset.UTC))
                .update();
    }

    @Override
    public List<LedgerEvent> latest(OwnerId owner, int limit) {
        return jdbc.sql("""
                        SELECT event_id, type, owner_id, resource_id, occurred_at
                          FROM activity
                         WHERE owner_id = :owner AND occurred_at >= now() - INTERVAL '30 days'
                         ORDER BY occurred_at DESC, event_id DESC
                         LIMIT :limit""")
                .param("owner", owner.value())
                .param("limit", limit)
                .query((rs, row) -> new LedgerEvent(
                        rs.getObject("event_id", UUID.class),
                        EventType.ofKey(rs.getString("type")),
                        new OwnerId(rs.getObject("owner_id", UUID.class)),
                        rs.getObject("resource_id", UUID.class),
                        rs.getObject("occurred_at", OffsetDateTime.class).toInstant()))
                .list();
    }
}
