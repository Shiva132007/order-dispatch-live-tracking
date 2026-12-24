EXPLAIN (ANALYZE, BUFFERS)
SELECT id, role, capacity, latitude, longitude, last_location_at
FROM actors
WHERE role = 'RIDER'
  AND last_location_at > CURRENT_TIMESTAMP - INTERVAL '60 seconds';
