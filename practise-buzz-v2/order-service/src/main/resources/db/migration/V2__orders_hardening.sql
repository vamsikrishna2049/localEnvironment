-- Upgrade total_price_cents to BIGINT (overflow protection), add BOLA owner_subject,
-- idempotency_key, and optimistic-locking version column
ALTER TABLE customer_orders
    ALTER COLUMN total_price_cents TYPE BIGINT;

ALTER TABLE customer_orders
    ADD COLUMN IF NOT EXISTS owner_subject VARCHAR(160) NOT NULL DEFAULT 'unknown',
    ADD COLUMN IF NOT EXISTS idempotency_key VARCHAR(128),
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

CREATE UNIQUE INDEX IF NOT EXISTS uq_orders_idempotency_key
    ON customer_orders (idempotency_key) WHERE idempotency_key IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_orders_owner_subject ON customer_orders (owner_subject);
