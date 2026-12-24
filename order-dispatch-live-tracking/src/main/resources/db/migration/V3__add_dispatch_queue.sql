ALTER TABLE actors
    ADD COLUMN IF NOT EXISTS last_location_at TIMESTAMP WITH TIME ZONE;

CREATE TABLE dispatch_jobs (
    order_id UUID PRIMARY KEY REFERENCES orders(id),
    status VARCHAR(16) NOT NULL,
    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX ix_dispatch_jobs_due
    ON dispatch_jobs (status, next_attempt_at, created_at);

CREATE TABLE dispatch_offers (
    offer_id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders(id),
    rider_id UUID NOT NULL REFERENCES actors(id),
    status VARCHAR(16) NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX ix_dispatch_offers_rider_pending
    ON dispatch_offers (rider_id, status, expires_at);

CREATE INDEX ix_dispatch_offers_expiration
    ON dispatch_offers (status, expires_at);

CREATE INDEX ix_dispatch_offers_order_rider
    ON dispatch_offers (order_id, rider_id);
