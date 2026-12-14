-- 006: external delivery channels (email, webpush).
-- Additive and reversible: dropping the new table/columns returns to 005 behaviour.

CREATE TABLE delivery_destinations (
    id UUID PRIMARY KEY,
    user_id VARCHAR(255) NOT NULL,
    channel VARCHAR(20) NOT NULL,
    destination_value TEXT NOT NULL,
    display_hint VARCHAR(64) NOT NULL,
    status VARCHAR(20) NOT NULL,
    consented_at TIMESTAMPTZ NOT NULL,
    invalidated_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT delivery_destinations_channel_check CHECK (channel IN ('email', 'webpush')),
    CONSTRAINT delivery_destinations_status_check CHECK (status IN ('active', 'invalid', 'revoked'))
);

-- At most one active destination per (user, channel).
CREATE UNIQUE INDEX delivery_destinations_one_active
    ON delivery_destinations (user_id, channel)
    WHERE status = 'active';

CREATE INDEX delivery_destinations_channel_status
    ON delivery_destinations (channel, status);

ALTER TABLE notifications ADD COLUMN error_code VARCHAR(64);
ALTER TABLE notifications ADD COLUMN provider_message_id VARCHAR(255);

-- Existing rows are all 'websocket'; adding NOT VALID first keeps the legacy
-- scan off the migration path, then VALIDATE fails loudly if any row is unknown.
ALTER TABLE notifications
    ADD CONSTRAINT notifications_channel_check
    CHECK (channel IN ('websocket', 'email', 'webpush')) NOT VALID;
ALTER TABLE notifications VALIDATE CONSTRAINT notifications_channel_check;

CREATE INDEX notifications_channel_status ON notifications (channel, status);
