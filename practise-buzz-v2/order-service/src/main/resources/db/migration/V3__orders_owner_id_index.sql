-- Composite index aligned with paginated GET /api/v1/orders (WHERE owner_subject = ? ORDER BY id DESC)
CREATE INDEX IF NOT EXISTS idx_orders_owner_id ON customer_orders (owner_subject, id DESC);
