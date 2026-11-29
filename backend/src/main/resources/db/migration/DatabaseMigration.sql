CREATE TABLE IF NOT EXISTS notifications (
    id UUID PRIMARY KEY,
    user_id VARCHAR(255) NOT NULL,
    title VARCHAR(200) NOT NULL,
    body TEXT NOT NULL,
    scheduled_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'scheduled',
    channel VARCHAR(50) NOT NULL DEFAULT 'websocket',
    attempts INT NOT NULL DEFAULT 0,
    max_attempts INT NOT NULL DEFAULT 5,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    delivered_at TIMESTAMP NULL,
    error_message TEXT NULL,
    temporal_workflow_id VARCHAR(255) NULL
);

ALTER TABLE notifications ADD COLUMN IF NOT EXISTS idempotency_key VARCHAR(255) NULL;

CREATE INDEX IF NOT EXISTS idx_notifications_user_id_status ON notifications (user_id, status);
CREATE INDEX IF NOT EXISTS idx_notifications_scheduled_at_status ON notifications (scheduled_at, status);
CREATE UNIQUE INDEX IF NOT EXISTS idx_notifications_user_idempotency
    ON notifications (user_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;
