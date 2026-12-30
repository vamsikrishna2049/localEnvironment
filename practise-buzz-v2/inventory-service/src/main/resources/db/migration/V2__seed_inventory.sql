INSERT INTO inventory_items (sku, name, available_qty, reserved_qty, unit_price_cents)
VALUES
    ('SKU-LAPTOP-001', 'Developer Workstation Laptop', 50, 0, 149900),
    ('SKU-MONITOR-002', '27-inch 4K IPS Monitor', 75, 0, 44900),
    ('SKU-KEYB-003', 'Mechanical Keyboard', 120, 0, 12900)
ON CONFLICT (sku) DO NOTHING;
