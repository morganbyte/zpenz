-- Eventos por enviar y actividad de cada persona (ADR-0011).

CREATE TABLE outbox (
    id           UUID        PRIMARY KEY,
    position     BIGINT      GENERATED ALWAYS AS IDENTITY,
    type         TEXT        NOT NULL,
    owner_id     UUID        NOT NULL REFERENCES app_user (id),
    resource_id  UUID        NOT NULL,
    occurred_at  TIMESTAMPTZ NOT NULL,
    sent_at      TIMESTAMPTZ
);

-- Solo los pendientes: buscarlos cuesta lo mismo aunque haya muchos enviados.
CREATE INDEX outbox_pending_idx ON outbox (position) WHERE sent_at IS NULL;
CREATE INDEX outbox_sent_idx ON outbox (sent_at) WHERE sent_at IS NOT NULL;

-- El identificador del evento es la llave: recibirlo dos veces no lo duplica.
CREATE TABLE activity (
    event_id     UUID        PRIMARY KEY,
    type         TEXT        NOT NULL,
    owner_id     UUID        NOT NULL REFERENCES app_user (id),
    resource_id  UUID        NOT NULL,
    occurred_at  TIMESTAMPTZ NOT NULL
);
CREATE INDEX activity_owner_idx ON activity (owner_id, occurred_at DESC, event_id DESC);
CREATE INDEX activity_expiration_idx ON activity (occurred_at);
