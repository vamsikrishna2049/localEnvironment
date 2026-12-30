-- Idempotency ledger preventing duplicate stock reservations or releases on retries
CREATE TABLE IF NOT EXISTS inventory_reservations (
    idempotency_key VARCHAR(128) PRIMARY KEY,
    sku             VARCHAR(64)  NOT NULL,
    quantity        INTEGER      NOT NULL CHECK (quantity > 0),
    operation       VARCHAR(16)  NOT NULL CHECK (operation IN ('RESERVE', 'RELEASE')),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_reservations_sku ON inventory_reservations (sku);
