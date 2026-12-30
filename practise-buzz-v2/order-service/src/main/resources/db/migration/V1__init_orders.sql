CREATE TABLE IF NOT EXISTS customer_orders (
    id                BIGSERIAL PRIMARY KEY,
    customer_email    VARCHAR(160) NOT NULL,
    sku               VARCHAR(64)  NOT NULL,
    quantity          INTEGER      NOT NULL CHECK (quantity > 0),
    total_price_cents INTEGER      NOT NULL CHECK (total_price_cents >= 0),
    status            VARCHAR(32)  NOT NULL,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_orders_sku ON customer_orders (sku);
CREATE INDEX IF NOT EXISTS idx_orders_status ON customer_orders (status);
