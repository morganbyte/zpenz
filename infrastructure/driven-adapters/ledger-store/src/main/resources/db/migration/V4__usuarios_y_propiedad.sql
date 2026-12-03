-- Usuarios, sesiones y dueño de cada dato del libro (ADR-0010).

CREATE TABLE app_user (
    id             UUID        PRIMARY KEY,
    email          TEXT        NOT NULL,
    password_hash  TEXT        NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT app_user_email_unique UNIQUE (email),
    CONSTRAINT app_user_email_lowercase CHECK (email = lower(email)),
    CONSTRAINT app_user_email_length CHECK (char_length(email) BETWEEN 3 AND 254)
);

-- Dueño de los datos anteriores a la Fase 5. '!' no es un hash: nadie puede entrar con él.
INSERT INTO app_user (id, email, password_hash)
VALUES ('00000000-0000-0000-0000-000000000001', 'historico@zpenz.invalid', '!');

-- ADD COLUMN ... DEFAULT no actualiza fila por fila: no dispara los triggers que impiden
-- cambiar asientos. Después se quita el valor por defecto para que nadie lo use por olvido.
ALTER TABLE account ADD COLUMN owner_id UUID NOT NULL
    DEFAULT '00000000-0000-0000-0000-000000000001' REFERENCES app_user (id);
ALTER TABLE account ALTER COLUMN owner_id DROP DEFAULT;
CREATE INDEX account_owner_idx ON account (owner_id, created_at, id);

ALTER TABLE journal_entry ADD COLUMN owner_id UUID NOT NULL
    DEFAULT '00000000-0000-0000-0000-000000000001' REFERENCES app_user (id);
ALTER TABLE journal_entry ALTER COLUMN owner_id DROP DEFAULT;

-- Un reverso tiene el mismo dueño que su original.
ALTER TABLE journal_entry ADD CONSTRAINT journal_entry_id_owner_unique UNIQUE (id, owner_id);
ALTER TABLE journal_entry ADD CONSTRAINT journal_entry_reversal_same_owner
    FOREIGN KEY (reversal_of, owner_id) REFERENCES journal_entry (id, owner_id);

-- Un asiento solo usa cuentas de su dueño. Si falta la cuenta o el asiento, lo reporta la
-- clave foránea.
CREATE FUNCTION check_entry_line_owner() RETURNS trigger
    LANGUAGE plpgsql AS
$$
DECLARE
    account_owner UUID;
    entry_owner   UUID;
BEGIN
    SELECT owner_id INTO account_owner FROM account WHERE id = NEW.account_id;
    SELECT owner_id INTO entry_owner FROM journal_entry WHERE id = NEW.journal_entry_id;
    IF account_owner <> entry_owner THEN
        RAISE EXCEPTION 'La cuenta % no es del dueño del asiento %', NEW.account_id, NEW.journal_entry_id
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER entry_line_same_owner
    BEFORE INSERT ON entry_line
    FOR EACH ROW EXECUTE FUNCTION check_entry_line_owner();

-- El dueño de una cuenta no cambia. El de un asiento tampoco: ya no admite cambios (V1).
CREATE FUNCTION reject_owner_change() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    IF NEW.owner_id <> OLD.owner_id THEN
        RAISE EXCEPTION 'El dueño de una cuenta no cambia' USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER account_owner_fixed
    BEFORE UPDATE ON account
    FOR EACH ROW EXECUTE FUNCTION reject_owner_change();

-- Las claves de idempotencia son de cada persona.
ALTER TABLE idempotency_key ADD COLUMN owner_id UUID NOT NULL
    DEFAULT '00000000-0000-0000-0000-000000000001' REFERENCES app_user (id);
ALTER TABLE idempotency_key ALTER COLUMN owner_id DROP DEFAULT;
ALTER TABLE idempotency_key DROP CONSTRAINT idempotency_key_pkey;
ALTER TABLE idempotency_key ADD PRIMARY KEY (owner_id, key);
CREATE INDEX idempotency_key_expiration_idx ON idempotency_key (owner_id, created_at);

-- Una sesión agrupa los refresh tokens que se van reemplazando. Solo se guarda su SHA-256.
CREATE TABLE auth_session (
    id          UUID        PRIMARY KEY,
    user_id     UUID        NOT NULL REFERENCES app_user (id),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    revoked_at  TIMESTAMPTZ
);
CREATE INDEX auth_session_user_idx ON auth_session (user_id);

CREATE TABLE refresh_token (
    token_hash  TEXT        PRIMARY KEY,
    session_id  UUID        NOT NULL REFERENCES auth_session (id) ON DELETE CASCADE,
    expires_at  TIMESTAMPTZ NOT NULL,
    used_at     TIMESTAMPTZ,
    CONSTRAINT refresh_token_hash_sha256 CHECK (token_hash ~ '^[0-9a-f]{64}$')
);
CREATE INDEX refresh_token_session_idx ON refresh_token (session_id);
