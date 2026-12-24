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
    idempotency_key VARCHAR(255) NOT NULL,
    CONSTRAINT uq_orders_customer_idempotency UNIQUE (customer_id, idempotency_key)
);
