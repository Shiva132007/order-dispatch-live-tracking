#!/usr/bin/env python3
"""Exercise the evaluation API with the documented rider/order workload."""

import argparse
import concurrent.futures
import hashlib
import hmac
import json
import math
import os
import threading
import time
import urllib.error
import urllib.request
import uuid
from collections import Counter, defaultdict


class Metrics:
    def __init__(self):
        self.lock = threading.Lock()
        self.latencies = defaultdict(list)
        self.errors = []

    def record(self, name, elapsed_ms, status, detail=""):
        with self.lock:
            self.latencies[name].append(elapsed_ms)
            if not 200 <= status < 300:
                self.errors.append({"request": name, "status": status, "detail": detail})

    def snapshot(self):
        with self.lock:
            return {name: list(values) for name, values in self.latencies.items()}, list(self.errors)


class Api:
    def __init__(self, base_url, metrics, timeout):
        self.base_url = base_url.rstrip("/")
        self.metrics = metrics
        self.timeout = timeout

    def request(self, name, method, path, token=None, payload=None, headers=None):
        request_headers = dict(headers or {})
        body = None
        if payload is not None:
            body = json.dumps(payload, separators=(",", ":")).encode("utf-8")
            request_headers["Content-Type"] = "application/json"
        if token:
            request_headers["Authorization"] = "Bearer " + token
        request = urllib.request.Request(
            self.base_url + path,
            data=body,
            headers=request_headers,
            method=method,
        )
        started = time.perf_counter()
        try:
            with urllib.request.urlopen(request, timeout=self.timeout) as response:
                response_body = response.read()
                status = response.status
                detail = ""
        except urllib.error.HTTPError as error:
            response_body = error.read()
            status = error.code
            detail = response_body.decode("utf-8", errors="replace")[:300]
        except (urllib.error.URLError, TimeoutError, OSError) as error:
            response_body = b""
            status = 0
            detail = type(error).__name__
        elapsed_ms = (time.perf_counter() - started) * 1000
        self.metrics.record(name, elapsed_ms, status, detail)
        try:
            parsed = json.loads(response_body) if response_body else None
        except (UnicodeDecodeError, json.JSONDecodeError):
            parsed = None
        return status, parsed, detail

    def request_raw(self, name, method, path, body, headers=None):
        request = urllib.request.Request(
            self.base_url + path,
            data=body,
            headers=dict(headers or {}),
            method=method,
        )
        started = time.perf_counter()
        try:
            with urllib.request.urlopen(request, timeout=self.timeout) as response:
                response_body = response.read()
                status = response.status
                detail = ""
        except urllib.error.HTTPError as error:
            response_body = error.read()
            status = error.code
            detail = response_body.decode("utf-8", errors="replace")[:300]
        except (urllib.error.URLError, TimeoutError, OSError) as error:
            response_body = b""
            status = 0
            detail = type(error).__name__
        self.metrics.record(name, (time.perf_counter() - started) * 1000, status, detail)
        return status, response_body, detail


def percentile(values, fraction):
    if not values:
        return None
    ordered = sorted(values)
    return round(ordered[min(len(ordered) - 1, math.ceil(fraction * len(ordered)) - 1)], 2)


def latency_summary(values):
    return {
        "count": len(values),
        "p50_ms": percentile(values, 0.50),
        "p95_ms": percentile(values, 0.95),
        "max_ms": round(max(values), 2) if values else None,
    }


def signed_webhook(secret, event_id, order_id, amount):
    raw_body = json.dumps(
        {
            "id": event_id,
            "type": "payment.succeeded",
            "data": {"order_id": order_id, "amount": amount},
        },
        separators=(",", ":"),
    )
    timestamp = str(int(time.time()))
    digest = hmac.new(
        secret.encode("utf-8"),
        (timestamp + "." + raw_body).encode("utf-8"),
        hashlib.sha256,
    ).hexdigest()
    return raw_body, "t=" + timestamp + ",v1=" + digest


def fail(message):
    raise RuntimeError(message)


def run(args):
    if not args.webhook_secret:
        fail("Set PAYMENT_WEBHOOK_SECRET to the webhook secret configured on the server.")
    if args.riders <= 0 or args.orders <= 0 or args.duration_seconds <= 0:
        fail("Riders, orders, and duration must all be positive.")
    metrics = Metrics()
    api = Api(args.base_url, metrics, args.request_timeout)
    headers = {"X-Demo-Access-Key": args.eval_access_key} if args.eval_access_key else {}
    actor_status, actors, _ = api.request(
        "fixture_creation",
        "POST",
        "/api/eval/actors",
        payload={
            "riders": args.riders,
            "restaurants": 1,
            "customers": args.orders,
            "near": {"lat": args.latitude, "lng": args.longitude},
            "rider_capacity": args.rider_capacity,
        },
        headers=headers,
    )
    if not 200 <= actor_status < 300 or not isinstance(actors, dict):
        fail("Evaluation actor creation failed; check the URL, evaluator flag, and access key.")
    riders = actors.get("riders", [])
    restaurants = actors.get("restaurants", [])
    customers = actors.get("customers", [])
    if len(riders) != args.riders or len(restaurants) != 1 or len(customers) != args.orders:
        fail("The evaluation actor endpoint returned an unexpected number of actors.")

    ready_times = {}
    assignment_counts = Counter()
    active_by_rider = Counter()
    offer_seen_at = {}
    invariant_lock = threading.Lock()
    invariant_counts = Counter()
    order_futures = []
    order_future_lock = threading.Lock()
    accepted_total = 0
    accepted_lock = threading.Lock()
    stop_pings = threading.Event()
    request_pool = concurrent.futures.ThreadPoolExecutor(
        max_workers=max(args.riders, args.concurrent_clients)
    )
    order_pool = concurrent.futures.ThreadPoolExecutor(max_workers=64)
    start_time = time.monotonic()
    workload_end = start_time + args.duration_seconds

    def ping_riders():
        ping_round = 0
        while time.monotonic() < workload_end and not stop_pings.is_set():
            cycle_started = time.monotonic()
            futures = []
            for index, rider in enumerate(riders):
                offset = (index % 11) * 0.00001 + ping_round * 0.000001
                futures.append(request_pool.submit(
                    api.request,
                    "rider_location_ping",
                    "POST",
                    "/api/riders/" + rider["id"] + "/location",
                    rider["token"],
                    {
                        "lat": round(args.latitude + offset, 6),
                        "lng": round(args.longitude + offset, 6),
                    },
                ))
            for future in concurrent.futures.as_completed(futures):
                future.result()
            ping_round += 1
            stop_pings.wait(max(0.0, args.ping_interval_seconds
                                - (time.monotonic() - cycle_started)))

    def create_order(index):
        customer = customers[index]
        key = "workload-" + str(uuid.uuid4())
        created_at = time.monotonic()
        status, order, detail = api.request(
            "order_creation",
            "POST",
            "/api/orders",
            customer["token"],
            {
                "restaurantId": restaurants[0]["id"],
                "total": float(args.order_total),
            },
            {"Idempotency-Key": key},
        )
        if not 200 <= status < 300 or not isinstance(order, dict):
            return None
        order_id = order.get("id")
        raw_body, signature = signed_webhook(
            args.webhook_secret,
            "evt-workload-" + str(uuid.uuid4()),
            order_id,
            float(args.order_total),
        )
        payment_status, _, _ = api.request_raw(
            "payment_webhook",
            "POST",
            "/api/payments/webhook",
            raw_body.encode("utf-8"),
            {"Content-Type": "application/json", "X-Signature": signature},
        )
        if not 200 <= payment_status < 300:
            return None
        ready_status, _, _ = api.request(
            "mark_ready",
            "POST",
            "/api/orders/" + order_id + "/status",
            restaurants[0]["token"],
            {"status": "READY"},
        )
        if not 200 <= ready_status < 300:
            return None
        ready_at = time.monotonic()
        with invariant_lock:
            ready_times[order_id] = (created_at, ready_at)
        return order_id

    def schedule_orders():
        for index in range(args.orders):
            due = start_time + args.duration_seconds * index / args.orders
            wait_for = due - time.monotonic()
            if wait_for > 0:
                time.sleep(wait_for)
            future = order_pool.submit(create_order, index)
            with order_future_lock:
                order_futures.append(future)

    def poll_rider(rider):
        nonlocal accepted_total
        status, response, _ = api.request(
            "offer_poll",
            "GET",
            "/api/riders/" + rider["id"] + "/offers",
            rider["token"],
        )
        if not 200 <= status < 300 or not isinstance(response, dict):
            return
        for offer in response.get("offers", []):
            offer_id = offer.get("offer_id")
            order_id = offer.get("order_id")
            if not offer_id or not order_id:
                continue
            with invariant_lock:
                if offer_id in handled_offers:
                    continue
                handled_offers.add(offer_id)
                offer_seen_at[offer_id] = time.monotonic()
            accept_status, _, detail = api.request(
                "offer_acceptance",
                "POST",
                "/api/riders/" + rider["id"] + "/offers/" + offer_id + "/accept",
                rider["token"],
                {},
            )
            if accept_status == 409 and (
                "no longer available" in detail.lower()
                or "expired" in detail.lower()
            ):
                with invariant_lock:
                    invariant_counts["expired_offer_rejections"] += 1
                return
            if not 200 <= accept_status < 300:
                return
            with invariant_lock:
                if time.monotonic() - offer_seen_at[offer_id] >= 30:
                    invariant_counts["expired_offer_acceptance"] += 1
                assignment_counts[order_id] += 1
                if assignment_counts[order_id] > 1:
                    invariant_counts["double_assignment"] += 1
                active_by_rider[rider["id"]] += 1
                if active_by_rider[rider["id"]] > args.rider_capacity:
                    invariant_counts["capacity_violation"] += 1
                timestamps = ready_times.get(order_id)
                if timestamps:
                    created_at, ready_at = timestamps
                    assignment_metrics["queue"].append(
                        max(0.0, (time.monotonic() - ready_at) * 1000)
                    )
                    assignment_metrics["assignment"].append(
                        max(0.0, (time.monotonic() - created_at) * 1000)
                    )
                assignment_metrics["count"] += 1
            pickup_status, _, _ = api.request(
                "mark_picked_up",
                "POST",
                "/api/orders/" + order_id + "/status",
                rider["token"],
                {"status": "PICKED_UP"},
            )
            delivery_status, _, _ = api.request(
                "mark_delivered",
                "POST",
                "/api/orders/" + order_id + "/status",
                rider["token"],
                {"status": "DELIVERED"},
            )
            if 200 <= pickup_status < 300 and 200 <= delivery_status < 300:
                with invariant_lock:
                    active_by_rider[rider["id"]] -= 1
            with accepted_lock:
                accepted_total += 1

    handled_offers = set()
    assignment_metrics = {"queue": [], "assignment": [], "count": 0}

    ping_thread = threading.Thread(target=ping_riders, name="rider-pings", daemon=True)
    producer_thread = threading.Thread(target=schedule_orders, name="order-producer", daemon=True)
    ping_thread.start()
    producer_thread.start()
    next_poll = start_time
    while time.monotonic() < workload_end:
        if time.monotonic() >= next_poll:
            futures = [request_pool.submit(poll_rider, rider) for rider in riders]
            for future in concurrent.futures.as_completed(futures):
                future.result()
            next_poll = time.monotonic() + args.offer_poll_interval_seconds
        else:
            time.sleep(min(0.1, next_poll - time.monotonic()))

    stop_pings.set()
    ping_thread.join()
    producer_thread.join()
    with order_future_lock:
        completed_order_futures = list(order_futures)
    for future in concurrent.futures.as_completed(completed_order_futures):
        future.result()

    grace_end = time.monotonic() + args.assignment_grace_seconds
    while time.monotonic() < grace_end:
        with invariant_lock:
            if accepted_total >= args.orders:
                break
        futures = [request_pool.submit(poll_rider, rider) for rider in riders]
        for future in concurrent.futures.as_completed(futures):
            future.result()
        time.sleep(args.offer_poll_interval_seconds)

    assignment_audit = Counter()
    capacity_audit = 0
    for rider in riders:
        status, orders_response, _ = api.request(
            "rider_assignment_audit",
            "GET",
            "/api/orders/rider",
            rider["token"],
        )
        if not 200 <= status < 300 or not isinstance(orders_response, list):
            continue
        active_count = 0
        for order in orders_response:
            assignment_audit[order.get("id")] += 1
            if order.get("status") in ("READY", "PICKED_UP"):
                active_count += 1
        if active_count > args.rider_capacity:
            capacity_audit += active_count - args.rider_capacity
    duplicates_found = sum(1 for count in assignment_audit.values() if count > 1)
    with invariant_lock:
        invariant_counts["double_assignment"] += duplicates_found
        invariant_counts["capacity_violation"] += capacity_audit

    request_pool.shutdown(wait=True)
    order_pool.shutdown(wait=True)
    workload_elapsed = max(0.001, min(time.monotonic(), workload_end) - start_time)
    latency_data, errors = metrics.snapshot()
    created_orders = sum(1 for future in completed_order_futures if future.result() is not None)

    client_results = run_concurrent_clients(
        args,
        api,
        request_pool_size=args.concurrent_clients,
    )
    with invariant_lock:
        invariants = dict(invariant_counts)
        assigned_count = assignment_metrics["count"]
        queue_delays = list(assignment_metrics["queue"])
        assignment_times = list(assignment_metrics["assignment"])

    report = {
        "api_workload": {
            "duration_seconds": args.duration_seconds,
            "orders_requested": args.orders,
            "orders_created": created_orders,
            "orders_assigned": assigned_count,
            "throughput_orders_per_second": round(created_orders / workload_elapsed, 3),
            "rider_pings_expected": args.riders * math.ceil(
                args.duration_seconds / args.ping_interval_seconds
            ),
            "rider_pings_per_second": round(
                len(latency_data.get("rider_location_ping", [])) / workload_elapsed, 2
            ),
            "request_latency_ms": {
                name: latency_summary(values) for name, values in sorted(latency_data.items())
            },
            "queue_delay_ms": latency_summary(queue_delays),
            "assignment_time_from_order_creation_ms": latency_summary(assignment_times),
            "errors": len(errors),
            "error_samples": errors[:10],
            "invariants": {
                "double_assignments": invariants.get("double_assignment", 0),
                "capacity_violations": invariants.get("capacity_violation", 0),
                "expired_offer_acceptances": invariants.get("expired_offer_acceptance", 0),
                "expired_offer_rejections": invariants.get("expired_offer_rejections", 0),
            },
        },
        "simultaneous_client_workload": client_results,
    }
    print(json.dumps(report, indent=2))
    return 1 if (
        created_orders != args.orders
        or assigned_count != args.orders
        or errors
        or any(invariants.values())
        or client_results["errors"]
    ) else 0


def run_concurrent_clients(args, api, request_pool_size):
    actors_status, actors, _ = api.request(
        "concurrency_fixture_creation",
        "POST",
        "/api/eval/actors",
        payload={
            "riders": 0,
            "restaurants": 0,
            "customers": request_pool_size,
            "near": {"lat": args.latitude, "lng": args.longitude},
            "rider_capacity": args.rider_capacity,
        },
        headers={"X-Demo-Access-Key": args.eval_access_key}
        if args.eval_access_key else {},
    )
    if not 200 <= actors_status < 300 or not isinstance(actors, dict):
        return {"clients": request_pool_size, "successes": 0, "errors": 1}
    customers = actors.get("customers", [])
    barrier = threading.Barrier(len(customers))

    def request_as_client(customer):
        barrier.wait()
        return api.request(
            "simultaneous_client_read",
            "GET",
            "/api/orders",
            customer["token"],
        )[0]

    started = time.perf_counter()
    with concurrent.futures.ThreadPoolExecutor(max_workers=len(customers)) as pool:
        statuses = list(pool.map(request_as_client, customers))
    elapsed = time.perf_counter() - started
    return {
        "clients": len(customers),
        "successes": sum(1 for status in statuses if 200 <= status < 300),
        "errors": sum(1 for status in statuses if not 200 <= status < 300),
        "wall_time_seconds": round(elapsed, 3),
        "throughput_requests_per_second": round(len(statuses) / max(elapsed, 0.001), 2),
        "request_latency_ms": latency_summary(
            api.metrics.snapshot()[0].get("simultaneous_client_read", [])
        ),
    }


def parse_args():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-url", default=os.environ.get("API_BASE_URL", "http://localhost:8080"))
    parser.add_argument("--webhook-secret", default=os.environ.get("PAYMENT_WEBHOOK_SECRET", ""))
    parser.add_argument("--eval-access-key", default=os.environ.get("EVAL_ACCESS_KEY", ""))
    parser.add_argument("--latitude", type=float, default=37.7749)
    parser.add_argument("--longitude", type=float, default=-122.4194)
    parser.add_argument("--riders", type=int, default=100)
    parser.add_argument("--orders", type=int, default=300)
    parser.add_argument("--duration-seconds", type=int, default=120)
    parser.add_argument("--rider-capacity", type=int, default=2)
    parser.add_argument("--order-total", type=float, default=12.50)
    parser.add_argument("--ping-interval-seconds", type=float, default=5.0)
    parser.add_argument("--offer-poll-interval-seconds", type=float, default=2.0)
    parser.add_argument("--assignment-grace-seconds", type=float, default=45.0)
    parser.add_argument("--concurrent-clients", type=int, default=300)
    parser.add_argument("--request-timeout", type=float, default=30.0)
    return parser.parse_args()


if __name__ == "__main__":
    try:
        raise SystemExit(run(parse_args()))
    except (RuntimeError, ValueError) as error:
        raise SystemExit(str(error))
