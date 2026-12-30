CREATE TABLE IF NOT EXISTS inventory_items (
    id               BIGSERIAL PRIMARY KEY,
    sku              VARCHAR(64)  NOT NULL UNIQUE,
    name             VARCHAR(160) NOT NULL,
    available_qty    INTEGER      NOT NULL CHECK (available_qty >= 0),
    reserved_qty     INTEGER      NOT NULL DEFAULT 0 CHECK (reserved_qty >= 0),
    unit_price_cents INTEGER      NOT NULL CHECK (unit_price_cents >= 0),
    version          BIGINT       NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_inventory_sku ON inventory_items (sku);
