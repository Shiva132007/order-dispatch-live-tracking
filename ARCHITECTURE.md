# Tomato Live architecture

Tomato Live is a Spring Boot API and a React/Vite client. PostgreSQL stores the
durable order, payment, dispatch, actor, rate-limit, and latest-location state.
There is no Redis, PostGIS, external message broker, or routing provider in the
current deployment.

## Request and event flow

```mermaid
flowchart LR
  C[Customer / shop / rider browser] -->|HTTPS + JWT| API[Spring Boot API]
  API --> DB[(PostgreSQL)]
  API -->|READY transaction inserts dispatch job| Q[(dispatch_jobs)]
  S[Scheduled dispatch worker] -->|short transaction; FOR UPDATE SKIP LOCKED| Q
  S -->|candidate search, offer, capacity reservation| DB
  R[Rider GPS ping every 5 s] -->|role-scoped UPDATE| API
  API -->|latest coordinates and timestamp| DB
  P[Payment provider simulator] -->|signed webhook| API
  API -->|event id + order transition in one transaction| DB
  T[Customer SSE connection] --> API
  API -->|poll current snapshot every 5 s| DB
  A[Support service] -->|persisted order and dispatch facts| DB
  A -->|optional function calls| AI[OpenAI Responses API]
```

The API and worker are modules in one deployable. Dispatch is asynchronous with
respect to the restaurant's HTTP status request: moving an order to `READY`
commits a dispatch job, then the scheduled worker processes it separately.

## Data model

| Table | Purpose and important constraints |
| --- | --- |
| `actors` | Customer, restaurant, and rider identities; rider capacity and latest coordinates/ping timestamp; unique normalized email for registered accounts. |
| `orders` | Customer, restaurant, optional assigned rider, amount, payment and order states, creation time; unique `(customer_id, idempotency_key)`. |
| `payment_events` | Verified webhook event ID, type, order, amount, processed timestamp; event ID primary key prevents replay processing. |
| `dispatch_jobs` | One durable queue row per order, with state and next attempt time; order ID is the primary key. |
| `dispatch_offers` | Rider offer, expiry, and outcome; partial unique index allows at most one pending offer per `(order_id, rider_id)`. |
| `api_rate_limit_windows` | Shared fixed-window counters keyed by actor and operation so limits apply across app instances. |

Order transitions are `PLACED → ACCEPTED → READY → PICKED_UP → DELIVERED`, with
cancellation allowed before pickup. A successful, amount-matched payment moves
`PLACED` to `ACCEPTED`; the restaurant then marks the order `READY`.

## Dispatch concurrency and capacity

Each worker transaction claims one due queue row using PostgreSQL
`FOR UPDATE SKIP LOCKED`, processes it, and commits. Multiple workers can skip
rows held by other workers. Rider acceptance locks the dispatch job before the
order and rider; expiry follows the same job/order ordering. This keeps the
critical lock order consistent. Rider capacity counts assigned active orders
and outstanding offers while holding the rider row lock. Offers expire after
30 seconds. Candidate ranking uses prior offer count first, then distance, so
riders who have received fewer offers are considered before closer riders.

The database queue avoids a separate broker and survives process restarts, but
it puts polling and coordination load on PostgreSQL. The current candidate
query uses a B-tree index on role and recent location; it calculates exact
straight-line distance in application code. Candidate searches can become a
database bottleneck at higher city scale.

## Location, tracking, and ETA

The API overwrites the rider's latest latitude, longitude, and ping time with
one role-scoped update. Pings older than 60 seconds make a rider ineligible and
are reported as offline. Location history is not retained. Customers connect
to an authenticated SSE stream. Each app instance polls PostgreSQL every five
seconds per distinct subscribed order and broadcasts snapshots to its local
subscribers.

ETA uses straight-line distance at an assumed 25 km/h, not road geometry or
traffic. While an order is `READY`, it estimates rider-to-restaurant plus
restaurant-to-customer legs. Terminal orders return a null ETA. A road-aware
ETA requires an external maps/routing service and is not part of this build.

## AI support and privacy

`POST /api/support/ask` first loads the caller's own order and tracking data.
The optional Responses API integration must call the `get_order_status` and
`classify_delay` tools. Both return values from the already loaded database
facts. If AI is not configured or the provider call fails, the API returns its
grounded deterministic response. The app does not persist support prompts or
answers and does not log successful prompt/answer content. Provider failures
are logged without the API key; keep `OPENAI_API_KEY` on the backend only.

## Trade-offs and current limits

- PostgreSQL backs the queue, concurrency locks, idempotency, and rate limits;
  this keeps deployment simple but makes database capacity central to throughput.
- Latest-location storage is cheap to update and query but does not support
  historical route replay.
- SSE polling works across instances without a pub/sub service, at the cost of
  repeated database reads.
- ETA is deterministic and explainable, but does not account for roads or
  traffic.
- The local simulator passed its workload, but the measured Render run assigned
  only 81 of 300 orders in the test window. See the deployment results in
  `README.md`; the deployed service has not met the full dispatch-throughput
  target.
