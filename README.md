# order-dispatch-live-tracking

## Backend foundation

The Spring Boot project is in `order-dispatch-live-tracking/`.

### Local configuration

Configure these Windows user environment variables before starting the app:

- `DB_PASSWORD`: password for the local PostgreSQL user.
- `JWT_SECRET`: Base64-encoded random secret containing at least 32 bytes.
- `EVAL_ACTORS_ENABLED`: set to `true` to expose the evaluation actor fixture endpoint locally. It defaults to `false`.
- `PAYMENT_WEBHOOK_SECRET`: secret used to verify payment webhook signatures. Configure the required deployment value through the environment; never commit it in this file.
- `OPENAI_API_KEY`: optional backend-only key for model-written support responses. Without it, support uses the grounded deterministic response.

See [`.env.example`](.env.example) for the local variable names. It is a reference file only: Spring Boot does not automatically load `.env`; export the values in the terminal or configure them in your IDE. Database schema changes are applied by Flyway migrations at startup. Existing databases are baselined and the payment migration backfills existing orders as `PENDING`; Hibernate validates the schema without changing it.

Restart VS Code or the terminal after changing environment variables. Do not commit secret values.

### Run and test

From the Maven project folder:

```cmd
mvnw.cmd spring-boot:run
```

Run the test suite with:

```cmd
mvnw.cmd test
```

Dispatch concurrency integration tests require the configured PostgreSQL database and clean up their own fixture records.

### React demo UI

The React/Vite dashboard in `frontend/` connects to the local API through a Vite proxy. Start PostgreSQL, then start the backend in one PowerShell terminal with the required local `DB_PASSWORD` and `JWT_SECRET` variables set:

```powershell
cd order-dispatch-live-tracking
$env:EVAL_ACTORS_ENABLED = "true"
.\mvnw.cmd spring-boot:run
```

In a second terminal, start the UI:

```powershell
cd frontend
npm install
npm run dev
```

Open `http://localhost:5173`, create the demo actors, place an order, simulate payment, mark it ready, accept the rider offer, then mark pickup and delivery. The dashboard polls rider offers and reads the customer's authenticated Server-Sent Events tracking stream. In the account dashboard, the rider can choose **Share device GPS location**; allow browser location access and keep that page open. Location pings are sent every five seconds. The customer map moves its rider marker as tracking updates arrive. Manual coordinates remain available for testing. Map tiles use OpenStreetMap with visible attribution; review the [tile usage policy](https://operations.osmfoundation.org/policies/tiles/) before production use. The payment action is a local evaluation shortcut, not a real payment; it is available only while `EVAL_ACTORS_ENABLED=true` and is disabled by the production profile. The demo records remain in the database when you clear the screen.

Run `npm run build` and `npm run lint` from `frontend/` to verify the UI. To proxy to a different local backend, copy `frontend/.env.example` to `frontend/.env.local` and change `VITE_BACKEND_PROXY_TARGET`.

### Deploy role accounts (Vercel + Render)

The Render Blueprint creates the shared backend and database; deploy the React app separately to Vercel. All three devices connect to this same backend, so each role sees the same order. Create the food shop account first, then create one customer and one delivery person account. During customer registration, choose **Use my current location** and allow the browser prompt; register the food shop and rider in the same delivery area. Accounts use individual email/password credentials; the Render `EVAL_ACCESS_KEY` is needed only to simulate a demo payment.

#### Current deployment links

- Frontend: [Tomato Live on Vercel](https://frontend-git-main-shiva132007s-projects.vercel.app/)
- API: [Tomato Live API on Render](https://tomato-live-api-kp3b.onrender.com/)
- API readiness: `https://tomato-live-api-kp3b.onrender.com/actuator/health/readiness`
- API docs: `https://tomato-live-api-kp3b.onrender.com/docs`

Checked on 2026-12-26: the Vercel page, Render readiness endpoint, and Swagger UI each returned HTTP 200 to unauthenticated requests. Render's free service may sleep while idle, so the first request after inactivity can take longer. A direct HTTP check confirms public reachability; open the Vercel link in an incognito window for the final browser-specific check.

1. Push this repository to GitHub. Create a Vercel project from it, set **Root Directory** to `frontend`, **Framework Preset** to Vite, build command to `npm run build`, and output directory to `dist`. Deploy once and copy the stable production domain, such as `https://your-project.vercel.app`.
2. In Render, create a Blueprint from the same GitHub repository and confirm the resources in the root `render.yaml`. When prompted for `FRONTEND_ORIGIN`, enter the Vercel production origin or a comma-separated list of allowed production origins (scheme and hostname only, no trailing slash). Wait for the API and PostgreSQL services to finish deploying.
3. In the Vercel project, add `VITE_API_BASE_URL` with the public Render API origin, for example `https://tomato-live-api.onrender.com` (use the actual URL shown by Render). Redeploy the Vercel project so this build-time variable is included.
4. In Render, open the API service's environment settings and copy the generated `EVAL_ACCESS_KEY`. Treat it as a secret. The Blueprint enables evaluation actors for the original demo and requires this key for demo actor creation and simulated payments; real role accounts are separate.
5. On device 1, register the food shop owner account. On device 2, register the customer account, choose that shop, place an order, and simulate payment using the Render demo key. The shop owner sees the order and marks it ready. On device 3, register the delivery person using coordinates in the same area; keep the page open to receive the offer, accept it, then mark pickup and delivery. Device 2 shows live tracking. Sign out and sign back in with each role's own credentials on that device.

The original share-link demo remains available from the sign-in page if you want to test its one-customer/one-rider two-device flow instead.

Use stable Vercel production domains; preview deployments need to be listed separately if you want them to call the API. Separate multiple exact origins in Render's `FRONTEND_ORIGIN` with commas. The free Render web service sleeps when idle, and its free PostgreSQL database expires after 30 days and has no backups. This is a learning demo, not production hosting; do not enter real payment details or store important data.

### Production profile

The `prod` profile requires `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, and `PAYMENT_WEBHOOK_SECRET`. Evaluation actors and API docs default to disabled (`APP_EVAL_ACTORS_ENABLED=false`, `APP_OPENAPI_ENABLED=false`). The Render evaluation Blueprint explicitly enables both; ordinary deployments should leave them disabled unless required. Only actuator health endpoints are exposed, liveness/readiness probes are enabled, and automatic Flyway baselining is disabled. A fresh database runs all migrations; an existing database with Flyway history through V5 applies V6 and V7 on startup. An existing schema without Flyway history must be baselined at its actual schema version deliberately.

Build the container from the Maven project folder:

```cmd
docker build -t tomato-live-backend .
```

Run it with `SPRING_PROFILES_ACTIVE=prod` and the required variables supplied by your secret manager. Health probes are available at `/actuator/health/liveness` and `/actuator/health/readiness`. Terminate TLS at a trusted load balancer or ingress, and configure database backups, monitoring, and restore drills in the deployment platform; those operational services are not provided by this repository.

The root `render.yaml` is a **free evaluation/demo** Blueprint for the Render API. It generates `JWT_SECRET` and `EVAL_ACCESS_KEY`, connects the app to its PostgreSQL database, and restricts CORS to `FRONTEND_ORIGIN`. It enables evaluation actors and `/docs` for that deployment. `PAYMENT_WEBHOOK_SECRET` is a manual secret field: set it in Render to the evaluator-required `whsec_aiopen_r2_test`; the value is intentionally not committed. After deployment, check `/actuator/health/readiness` and `/docs` on the service URL.

This free setup is not production-ready: the web service can sleep after inactivity, and the free PostgreSQL database expires after 30 days and has no backups. Do not store important or production data there. Upgrade both plans and configure backups before real production use. Use the evaluation webhook secret only for evaluation, not for a real payment provider. See [Render Blueprint documentation](https://render.com/docs/blueprint-spec) and [Render free plan limitations](https://render.com/docs/free).

### Role accounts and sign-in

The React app provides separate account entry and workspaces for **Customer**,
**Delivery person** (rider), and **Food shop owner** (restaurant). Each device
can register or sign in with its own email and password. During registration,
**Use my current location** asks the browser for permission and fills in the
device coordinates; they can also be entered manually if access is denied.
Register the food shop owner first, then use that account when placing a
customer order. The delivery person and food shop should be in the same area
as the customer's delivery address so dispatch can find an available rider.

Registration is available at `POST /api/auth/register`; sign-in is
`POST /api/auth/login`. Passwords are hashed before persistence, emails are
normalized, and the role is included in a signed JWT. Public registration does
not allow admin accounts. The browser keeps the short-lived token in
`sessionStorage`; signing out removes it.

The customer workspace lists registered food shops, creates orders, and
subscribes to live tracking. The food shop owner workspace lists only orders
for that account and marks paid orders ready. The delivery person workspace
updates rider location, receives dispatch offers, accepts an offer, and marks
pickup and delivery. API reads and status changes are scoped to the account
identity and role in the JWT.

#### Test accounts

The public app does not ship shared or seeded email/password accounts. For a
manual test, register a customer, food shop owner, and delivery person from the
sign-in page using test-only email addresses you control. Keep the restaurant,
customer, and rider in the same area. For API/load testing, the simulator
creates temporary evaluation actors and JWTs; it does not create reusable
password logins. Never put real passwords or the Render `EVAL_ACCESS_KEY` in
this repository.

#### Feature status

| Feature | Status |
| --- | --- |
| Role authentication, validation, account-scoped API access | Implemented; backend tests pass. |
| Legal order transitions and idempotent creation | Implemented; backend tests pass. |
| Rider location and 60-second offline rule | Implemented with latest-location PostgreSQL writes. |
| Asynchronous dispatch, expiring offers, capacity/double-assignment guards | Implemented; local concurrency tests pass. Render workload kept the invariants but assigned only 81/300 orders in the measured window. |
| SSE tracking, map marker, estimated travel time | Implemented; ETA is straight-line based, not road/traffic routing. |
| Signed idempotent payment webhook | Implemented; MockMvc integration test covers processing and replay. |
| Grounded AI support and delay classification | Implemented; deterministic fallback works without a model key. |
| Rate limiting | PostgreSQL-backed limits for order creation and rider location updates. |
| Batching and surge-aware assignment | Not implemented. |

See [ARCHITECTURE.md](ARCHITECTURE.md) for the component diagram, data model,
concurrency rules, and design trade-offs.

For the learning demo, customer payment still uses the protected
`EVAL_ACCESS_KEY` simulation; it does not charge a card. Find the key in the
Render API service environment settings and enter it in the customer workspace.
This key is separate from each person's email and password.

The original shared-device workflow remains available from the sign-in page's
demo link. Its `POST /api/eval/actors` endpoint is available only when
`EVAL_ACTORS_ENABLED=true`; it creates temporary customer, restaurant, and
rider actors and returns signed JWTs. Interactive API documentation is
available at `http://localhost:8080/docs`.

Existing databases receive the account columns through Flyway migration V4.
New accounts can sign in after the backend deploy completes and the migration
has run.

API errors use a consistent JSON response containing `timestamp`, `status`, `error`, `message`, and `path`.

### Payment and order lifecycle

`POST /api/payments/webhook` accepts a signed `payment.succeeded` event. The exact header format is `X-Signature: t=<unix seconds>,v1=<hex HMAC-SHA256(secret, "<t>.<raw body>")>`; verification signs the original request bytes and rejects timestamps more than five minutes from server time. Each event ID is stored once; the order total must match the paid amount before the order moves from `PLACED` to `ACCEPTED`.

Configure `PAYMENT_WEBHOOK_SECRET` in the deployment secret settings; the evaluation deployment expects `whsec_aiopen_r2_test`. The Render Blueprint prompts for this value and does not generate a different one. Event IDs are stored idempotently.

`POST /api/orders/{id}/status` accepts `{"status":"..."}`. Payment alone moves an order to `ACCEPTED`; the owning restaurant can move it to `READY`, the assigned rider can move it to `PICKED_UP` then `DELIVERED`, and a customer/restaurant/admin can cancel before pickup subject to ownership.

The primary order JSON shape remains `{"id":"<uuid>","status":"<status>","total":0.00}`. The documented customer, rider, tracking, and support routes are:

- `POST /api/orders` creates an idempotent customer order; provide `Idempotency-Key`.
- `GET /api/orders/{id}` reads an order subject to role/ownership checks.
- `POST /api/orders/{id}/status` changes a legal order status.
- `POST /api/riders/{id}/location` records the authenticated rider's latest ping.
- `GET /api/riders/{id}/offers` lists offers; `POST /api/riders/{id}/offers/{offerId}/accept` accepts one.
- `GET /api/orders/{id}/track` opens the authenticated customer's SSE tracking stream.
- `POST /api/support/ask` returns persisted order/tracking evidence and a delay reason.
- `/docs` serves the Swagger UI in the evaluation deployment.

The evaluation fixture contract is unchanged: `POST /api/eval/actors` accepts `{"riders":n,"restaurants":n,"customers":n,"near":{"lat":number,"lng":number},"rider_capacity":2}` and returns actors with IDs and JWT tokens. `GET /api/riders/{id}/offers` returns `{"offers":[{"offer_id":"...","order_id":"..."}]}`.

### Rider location and dispatch

`POST /api/riders/{id}/location` accepts `{"lat": ..., "lng": ...}` from that rider's JWT. The latest location and server timestamp are stored on the rider actor; locations older than 60 seconds are treated as offline. Pings update the latest position rather than appending a location history.

When a restaurant moves a paid order to `READY`, the same database transaction adds a durable dispatch job. A scheduled worker claims one due job per short transaction with `FOR UPDATE SKIP LOCKED`, so app instances do not block on the same queue row and each job's locks are released promptly. It searches riders with a ping newer than 60 seconds, within `app.dispatch.search-radius-km` (default 5 km), ranking by the count of prior offers first, then distance. Rider capacity is reserved across active orders and outstanding offers under a rider row lock; acceptances lock the dispatch job before the order and rider. Pending offers are unique per order/rider in the database. Offers expire after 30 seconds; the worker then retries with the next eligible rider. Flyway V5 adds the partial B-tree index on `(role, last_location_at)`; V6 repairs duplicate pending-offer rows before adding an interim uniqueness guard, and V7 retains the intended per-order/per-rider uniqueness while allowing a job to offer multiple riders.

Riders should send location pings about every five seconds. A ping updates the rider's latest coordinates with a single role-scoped `UPDATE`; no rider row is first selected and locked. The initial dispatch lookup uses the V5 B-tree index to select recent riders, then computes exact distance in application code. No PostGIS or Redis service is configured: the workload simulator reports ping-write rate and assignment/queue latency, and `scripts/benchmark_rider_lookup.sql` runs `EXPLAIN (ANALYZE, BUFFERS)` for the indexed candidate query. Add a spatial service only after those measurements show the indexed candidate scan is insufficient; do not enable an unconfigured dependency.

Riders can poll `GET /api/riders/{id}/offers`, which returns `{"offers":[{"offer_id":"...","order_id":"..."}]}`, and accept with `POST /api/riders/{id}/offers/{offerId}/accept`. Accepting assigns the rider to the order; the rider then uses the order status endpoint to mark pickup and delivery. A rider must keep sending location pings to remain eligible for new dispatch offers.

The API applies PostgreSQL-backed fixed-window rate limits per authenticated actor: order creation defaults to 20 requests per 60 seconds, and rider location updates default to 20 requests per 60 seconds. The database upsert makes the counters shared across app instances. Exceeded limits return the standard API error JSON with HTTP `429` and a `Retry-After` header. Settings can be changed with `APP_RATE_LIMIT_ORDER_CREATE_MAX`, `APP_RATE_LIMIT_LOCATION_PING_MAX`, and `APP_RATE_LIMIT_WINDOW_SECONDS`. Old counter windows are deleted periodically.

Customers can open `GET /api/orders/{id}/track` with their customer JWT to receive Server-Sent Events named `tracking`. The stream sends an initial snapshot and updates every five seconds with order status, the rider's last location and online state, and an estimated ETA. ETA is a straight-line estimate using an assumed 25 km/h average speed (not road routing or traffic). In `READY`, it includes the rider-to-restaurant and restaurant-to-customer legs; after `DELIVERED` or `CANCELLED`, ETA is `null`. Before a rider is assigned or while the rider is offline, ETA is also `null`. Evaluation actors use `near.lat`/`near.lng` as their initial locations.

Tracking works across application instances through the shared PostgreSQL state: each instance keeps only its own SSE emitters and polls one snapshot per distinct subscribed order every five seconds. An update committed by any instance is therefore visible to every instance's next poll without a separate pub/sub service. Database polling cost scales with the number of distinct tracked orders per instance, not the number of connected customers on the same order. The Render Blueprint runs one web instance by default; scale out only with a PostgreSQL plan sized for that polling and request workload.

### Customer support and dispatch reason

Customers can ask about their own order with `POST /api/support/ask` and a customer JWT:

```json
{
  "orderId": "<order UUID>",
  "question": "Where is my order?"
}
```

The service reads the persisted order, payment state, dispatch job/offers, and current tracking snapshot. It answers with the stored status, the latest rider coordinates only when the rider has pinged within 60 seconds, and the available ETA. Questions about delays return a reason code and evidence from the recorded state (including queued dispatch, pending/expired offers, and stale location). The response is deterministic when no model provider is configured or a provider request fails. All returned status, location, ETA, delay reason, and evidence fields are populated from the service's database results. The default overall-order-age threshold is 30 minutes and can be changed with `APP_SUPPORT_LATE_THRESHOLD_MINUTES`; because stage-transition timestamps are not stored, support does not claim how long an individual preparation or delivery stage has taken.

Support can also use the OpenAI Responses API function-calling flow. Set `OPENAI_API_KEY` in the backend secret environment and optionally set `OPENAI_MODEL` (default `gpt-5-mini`). The model must call the `get_order_status` and `classify_delay` tools before it can answer; those tool results come from the customer's persisted order/tracking response. If the key is missing or the provider request fails, the endpoint returns the existing grounded deterministic answer. The model key is optional and must never be added to Vercel or committed to the repository.

#### AI usage log

AI is called only for an authenticated customer request to `POST /api/support/ask`,
and only when the backend has `OPENAI_API_KEY`. Each enabled request makes a
Responses API tool-call request and a follow-up request with the tool results.
The required tool names are `get_order_status` and `classify_delay`. The app
does not persist prompt/answer content or write successful AI responses to its
logs. Provider failures produce a warning and use the grounded fallback. The
model receives the customer's question, order ID, and results derived from that
customer's order; the API key stays on the backend.

### Workload verification

Run the API simulator against a dedicated evaluation database. It creates 100 riders, one restaurant, and 300 customers; sends rider location updates at five-second intervals; creates 300 orders over 120 seconds; signs payment webhooks; marks orders ready; polls and accepts dispatch offers; and completes deliveries. It then runs a separate burst of 300 simultaneous authenticated `GET /api/orders` requests. Simulator actors/orders remain in the database, so do not point it at a database with important data.

From the repository root in PowerShell, set the same webhook secret configured on the test server and run:

```powershell
$env:PAYMENT_WEBHOOK_SECRET = "whsec_aiopen_r2_test"
$env:EVAL_ACCESS_KEY = "<Render EVAL_ACCESS_KEY, if required>"
python .\scripts\workload_simulator.py --base-url https://your-api.example
```

For a local run, start the backend with `EVAL_ACTORS_ENABLED=true`, `APP_OPENAPI_ENABLED=true`, and `PAYMENT_WEBHOOK_SECRET` set, then use `http://localhost:8080`. The simulator reports request p50/p95/max latency, rider ping write rate, order throughput, queue delay, order-to-assignment time, errors, assignment/capacity/expiry invariants, and the separate concurrent-client burst results. `scripts/benchmark_rider_lookup.sql` can be run with `psql` against the same loaded database to inspect the current B-tree candidate query plan.

Deployment starts with `DB_POOL_MAX=20` per instance and a four-thread Spring scheduling pool; dispatch polls every second and tracking snapshots every five seconds. These are starting settings, not a capacity claim. Record the simulator and SQL benchmark results for the actual deployment database before claiming support for 300 orders per two minutes or 300 simultaneous clients. If the workload does not complete, reduce the pool or increase measured capacity only after checking the database connection limit and service plan.

#### Local verification results

On 2026-12-24, the complete simulator passed on this Windows development environment with Java 21, a local PostgreSQL database, and one local application instance. The app used the default-profile connection pool; the Render `DB_POOL_MAX=20` setting was not exercised. Results:

| Workload/metric | Measured result |
| --- | ---: |
| Orders created over 120 seconds | 300/300 (2.50 orders/s) |
| Rider location pings | 2,400/2,400 (20.0 writes/s; five-second cadence) |
| Orders assigned and delivered | 300/300 |
| Duplicate assignments / capacity violations / expired-offer acceptances | 0 / 0 / 0 |
| API request errors | 0 |
| Ready-to-accept queue delay | p50 1,758 ms; p95 2,892 ms; max 3,576 ms |
| Order-create-to-assignment time | p50 1,817 ms; p95 2,938 ms; max 3,612 ms |
| Order creation latency | p50 21 ms; p95 38 ms |
| Rider ping latency | p50 67 ms; p95 112 ms |
| Offer acceptance latency | p50 21 ms; p95 65 ms |
| Separate 300-client authenticated request burst | 300/300 successes; 0.299 s wall time; p50 165 ms; p95 231 ms |
| Indexed rider lookup at 100 recent riders | PostgreSQL used `ix_actors_role_last_location_at`; 100 rows, 0.276 ms execution, 59 shared-buffer hits |

The 300-client result is one short local burst, not 300 sustained sessions or a production guarantee. The SQL lookup timing is one warm-cache `EXPLAIN ANALYZE` sample, not a sustained benchmark. These results show the database-backed queue and current B-tree lookup handled this test workload locally; they do not establish Render capacity or justify a spatial service. Repeat both tests on the deployment plan and database before making a production capacity claim.

Dispatch ranks candidates by prior offer count first, then by distance. Admin JWTs can read individual orders for operational support; customer, restaurant, and rider reads remain scoped to their own orders.

#### Deployment workload results

On 2026-12-25, the simulator ran against the Render API at `https://tomato-live-api-kp3b.onrender.com`. The fixture created 100 riders, 300 order customers, one restaurant, and 300 orders. The separate 300-client read burst created 300 additional customers. These rows remain in the Render database.

| Workload/metric | Measured result |
| --- | ---: |
| Orders created over 120 seconds | 300/300 (2.50 orders/s) |
| Orders assigned and delivered during the run | 81/300 |
| Rider location pings | 1,100/2,400 expected (9.17 writes/s vs. 20 expected) |
| Duplicate assignments / capacity violations / expired-offer acceptances | 0 / 0 / 0 |
| Simulator request errors | 5 (2 late offer acceptance conflicts; 3 rider audit network errors) |
| Ready-to-accept queue delay | p50 116,383 ms; p95 126,192 ms; max 128,445 ms |
| Order-create-to-assignment time | p50 135,021 ms; p95 151,230 ms; max 163,437 ms |
| Order creation latency | p50 5,023 ms; p95 14,015 ms |
| Rider ping latency | p50 4,448 ms; p95 11,776 ms |
| Payment webhook latency | p50 3,491 ms; p95 11,716 ms |
| Separate 300-client authenticated read burst | 300/300 successes; 4.72 s wall time; p50 2,717 ms; p95 4,408 ms |

This Render run preserved the no-double-assignment and rider-capacity invariants, and served all 300 simultaneous reads. It did **not** meet the dispatch throughput target: only 81 orders were assigned and delivered in the simulator window, with long queue delay and high API latency. The deployed plan/database is not handling the full workload at the configured rate. Do not claim the 300-order dispatch scenario passes on Render until the service and database capacity or dispatch throughput are improved and a fresh run completes all orders. The earlier local run above passed on a different environment and is not evidence of Render capacity.
