WITH duplicate_pending_offers AS (
    SELECT offer_id,
           ROW_NUMBER() OVER (
               PARTITION BY order_id
               ORDER BY created_at, offer_id
           ) AS offer_number
    FROM dispatch_offers
    WHERE status = 'PENDING'
)
UPDATE dispatch_offers
SET status = 'EXPIRED'
WHERE offer_id IN (
    SELECT offer_id
    FROM duplicate_pending_offers
    WHERE offer_number > 1
);

CREATE UNIQUE INDEX uq_dispatch_offers_one_pending_per_order
    ON dispatch_offers (order_id)
    WHERE status = 'PENDING';
