DROP INDEX uq_dispatch_offers_one_pending_per_order;

CREATE UNIQUE INDEX uq_dispatch_offers_one_pending_per_order_rider
    ON dispatch_offers (order_id, rider_id)
    WHERE status = 'PENDING';
