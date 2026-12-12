CREATE TABLE IF NOT EXISTS websocket_presence (
    user_id VARCHAR(255) PRIMARY KEY,
    instance_id VARCHAR(255) NOT NULL,
    connected_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_seen_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_websocket_presence_last_seen_at
    ON websocket_presence (last_seen_at);
