CREATE TABLE IF NOT EXISTS actors (
    id UUID PRIMARY KEY,
    role VARCHAR(16) NOT NULL,
    capacity INTEGER,
    latitude NUMERIC(9, 6),
    longitude NUMERIC(9, 6),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE IF NOT EXISTS orders (
    id UUID PRIMARY KEY,
    customer_id UUID NOT NULL,
    restaurant_id UUID NOT NULL,
    total NUMERIC(12, 2) NOT NULL,
    status VARCHAR(255) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL
);

ALTER TABLE orders
    ADD COLUMN IF NOT EXISTS rider_id UUID;

ALTER TABLE orders
    ADD COLUMN IF NOT EXISTS payment_status VARCHAR(16);

UPDATE orders
SET payment_status = 'PENDING'
WHERE payment_status IS NULL;

ALTER TABLE orders
    ALTER COLUMN payment_status SET DEFAULT 'PENDING',
    ALTER COLUMN payment_status SET NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS ux_orders_customer_idempotency
    ON orders (customer_id, idempotency_key);

CREATE TABLE IF NOT EXISTS payment_events (
    event_id VARCHAR(200) PRIMARY KEY,
    type VARCHAR(64) NOT NULL,
    order_id UUID NOT NULL REFERENCES orders(id),
    amount NUMERIC(12, 2) NOT NULL,
    processed_at TIMESTAMP WITH TIME ZONE NOT NULL
);
