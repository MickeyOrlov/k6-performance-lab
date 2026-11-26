# Study 01 — A payment call inside a transaction

**Question.** Where does checkout stop scaling, and why does the product catalogue — which
never calls the payment provider — slow down with it?

**Answer.** Each order kept a database connection checked out for the whole 100 ms payment
call. With 5 connections that caps the shop at about 50 paid orders/s, whatever the CPU or the
database could do. Every request needs one of those 5 connections, so past the cap the
catalogue queued behind checkout: its p95 went from **3 ms to 17 s**. A 4× bigger pool moved the
wall 4× further out (193/s). Moving the payment call out of the transaction removed it: **300
orders/s at p95 104 ms on the same 5 connections**, with no errors, and the staircase ran out
before the shop did.

![Paid orders/s, checkout p95 and catalogue p95 against the offered order rate, for the three variants](scaling.svg)

## The system

- `POST /orders`: reserve stock, charge the payment provider, mark the order paid
  ([OrderService](../../sut/src/main/java/lab/shop/OrderService.java)).
- `GET /products/{id}`: one indexed lookup, about 2 ms.
- The payment provider is WireMock with a fixed 100 ms delay and async responses, so the stub
  itself is never the bottleneck.
- Hikari pool of 5 connections with a 5 s connection timeout (503 after that). Tomcat runs 200
  worker threads.
- Each container has 2 CPUs (shop, Postgres, k6) and fixed memory, all on one machine with
  Docker Desktop and 10 cores. Postgres is fresh for each variant, and the JVM is warmed by a
  15 s smoke run first.

The one switch under study is `LAB_PAYMENT_IN_TRANSACTION`:

| Variant | Code | Pool |
|---|---|---:|
| `bug-pool-5` | one transaction: reserve → **charge** → mark paid | 5 |
| `bug-pool-20` | the same code, "just add connections" | 20 |
| `fixed-pool-5` | transaction (reserve) → **charge** → transaction (mark paid), with a compensating release on a failed charge | 5 |

## Prediction, from the smoke run, before the staircase

By Little's law, a resource with *N* slots, each held for *W* seconds per request, completes
at most *N / W* requests per second.

A checkout holds its connection for about the payment delay plus its SQL: W ≈ 0.100 + ~0.005 s.
The smoke run measured a whole order at 110–120 ms end to end.

| Variant | Predicted ceiling | Why |
|---|---:|---|
| `bug-pool-5` | ≈ 45–48 orders/s | 5 / 0.105 s |
| `bug-pool-20` | ≈ 190 orders/s | 20 / 0.105 s |
| `fixed-pool-5` | well above 300/s | W drops to the SQL only (around 1 ms), so 5 / 0.001 s is in the thousands |

The catalogue should be fine below the ceiling and collapse above it. Hikari hands out
connections to waiters in arrival order, so a catalogue read waits behind the checkouts.

## Workload model

[k6/studies/01-connection-pool.ts](../../k6/studies/01-connection-pool.ts)

- **Open model.** `ramping-arrival-rate` schedules order arrivals by the clock. In a closed
  model (fixed VUs looping), each VU waits for its slow response before sending the next
  request, so a struggling shop would quietly be offered *less* load and the curve would
  flatten out of politeness. Real customers do not wait for each other.
- **Staircase.** 25 → 50 → 75 → 100 → 150 → 200 → 300 orders/s. Each step ramps for 5 s and
  then holds for 25 s.
- **A bystander.** `browse` reads products at a constant 50/s for the whole run. It never
  changes, so any change in its latency is caused by checkout.
- **Per-step numbers.** Each sample is tagged with its step, and a no-op threshold per step
  makes k6 export that sub-metric. Without this, k6 reports one p95 over the whole run, which
  says nothing about where the system bends ([k6/lib/steps.ts](../../k6/lib/steps.ts)).
- **The service level** is checkout p95 < 500 ms, catalogue p95 < 200 ms and < 1% errors.
  Both broken variants fail it, and that is expected.

## Results

k6's own numbers per step (OK/s is successful requests only), followed by the shop's metrics
from Prometheus over the same window. Raw k6 summaries: [results/](results/).

### Client side (k6)

| Offered orders/s | **bug-pool-5** OK/s | p95 | errors | **bug-pool-20** OK/s | p95 | **fixed-pool-5** OK/s | p95 |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 25 | 25.0 | 111 ms | 0.0% | 25.0 | 112 ms | 25.0 | 111 ms |
| 50 | 49.4 | 2.25 s | 0.4% | 50.0 | 109 ms | 50.0 | 108 ms |
| 75 | 55.0 | 10.40 s | 12.3% | 75.0 | 109 ms | 75.0 | 107 ms |
| 100 | 57.2 | 17.64 s | 19.6% | 100.0 | 110 ms | 100.0 | 106 ms |
| 150 | 44.7 | 18.20 s | 22.1% | 150.0 | 117 ms | 150.0 | 105 ms |
| 200 | 45.8 | 17.69 s | 22.6% | 190.1 | 2.47 s | 200.0 | 105 ms |
| 300 | 47.5 | 17.44 s | 22.0% | 191.8 | 6.03 s | 300.0 | 104 ms |

The catalogue, which is the same 50 reads/s in every row:

| Offered orders/s | bug-pool-5 catalogue p95 | errors | bug-pool-20 catalogue p95 | fixed-pool-5 catalogue p95 |
|---:|---:|---:|---:|---:|
| 25 | 3 ms | 0.0% | 3 ms | 3 ms |
| 50 | 2.14 s | 0.3% | 2 ms | 2 ms |
| 100 | 17.45 s | 19.4% | 1 ms | 1 ms |
| 200 | 17.69 s | 21.3% | 2.38 s | 1 ms |
| 300 | 17.40 s | 16.8% | 5.97 s | 1 ms |

### Server side (Prometheus, whole run)

| Measure | bug-pool-5 | bug-pool-20 | fixed-pool-5 |
|---|---:|---:|---:|
| peak paid orders/s (`201`, 20 s rate) | **50.6** | **192.9** | **300.0** |
| max requests waiting for a connection | 194 | 179 | 0 |
| average wait to get a connection | 1.88 s | 0.29 s | 0.01 ms |
| pool timeouts (→ 503) | 2,456 | 2 | 0 |
| max busy Tomcat threads (of 200) | 200 | 200 | 33 |
| longest single connection hold | 231 ms | 525 ms | 95 ms |

k6 counted 1,857 checkout and 645 catalogue responses with status 503 in `bug-pool-5`, which
agrees with Hikari's own count of timeouts. Every other response was a 201 or a 200: no
timeouts, resets or 500s.

## Reading it

**1. The prediction held, and the inverse proves the cause.** Measured ceilings were 50.6 and
192.9 orders/s, against predictions of 45–48 and 190. Turned around, Little's law gives the
time each order held a connection: *W = N / throughput* = 5 / 50.6 ≈ **99 ms** and
20 / 192.9 ≈ **104 ms**. Both are the payment provider's 100 ms. The connection was not busy
with SQL; it was waiting on someone else's network call. Raising the pool from 5 to 20 changed
the ceiling by exactly 4×, which is what a slot-bound resource does. A CPU- or lock-bound
system would not scale linearly with the pool.

**2. A slow dependency in one endpoint took down an endpoint that never calls it.** The
catalogue does one 2 ms query, but it needs a connection from the same pool. Above the ceiling
it queued behind checkouts and failed the same way they did: p95 3 ms → 17 s, 1 in 5 requests
a 503. In production this looks like "the whole site is slow" while the root cause sits in the
checkout code.

**3. There are two queues, not one.** The pool timeout is 5 s, yet latency reached 17 s. All
200 Tomcat threads were busy (194 of them waiting in Hikari), so new requests waited for a
*thread* before they could even start waiting for a *connection*. Nothing bounds that first
wait. The 503 says "5 s", but the user waited three times as long.

**4. "Add connections" moves the wall; it does not remove it.** `bug-pool-20` passed
everything up to 150/s and then hit the same curve. At 200/s it shows 2.5 s p95 with 0% errors:
the queue builds up below the 5 s timeout, so a dashboard of errors alone would show nothing.
It also costs 4× the database connections, and it is fragile. If the provider slows from 100 ms
to 1 s, a 20-connection pool falls back to 20 orders/s.

**5. The fix removes the dependency between the pool and the provider.** With the payment
call outside the transaction, a checkout holds a connection for two short transactions. These
are below Hikari's 1 ms metric resolution, so the "average hold" row reads ~0. The pool never
had a waiter, and checkout p95 (104 ms) is just the provider's latency. Little's law checks out
on the threads too: 300/s × 0.105 s ≈ 32 requests in flight, and Tomcat's peak was 33 busy
threads.

## What the load generator said about itself

`bug-pool-5` reported **18,488 dropped iterations**. In an open model k6 needs
*VUs = rate × response time*. At 300/s and 17 s that is about 5,000 VUs, and this run allows
900 for checkout and 300 for browse. When no VU is free, k6 does not send the request but
counts it as dropped.

So in the broken steps the *sent* load was lower than the nominal rate. The latencies in those
rows are a lower bound, and the shop was not offered the full 300/s. This is reported, not
hidden: raising `maxVUs` would only produce a longer queue, not a different conclusion. The
fixed variant needed at most 120 VUs and dropped nothing. The generator's own CPU was not
measured in this run; that is the first thing to add before trusting results near its limits.

## The fix has a price

Moving the call out of the transaction trades a capacity bug for a consistency question.
Between the two transactions an order exists as `PENDING`.

- A failed charge is compensated by releasing the stock and marking the order
  `PAYMENT_FAILED`. [PaymentOutsideTransactionTest](../../sut/src/test/java/lab/shop/PaymentOutsideTransactionTest.java)
  covers this.
- A crash *after* a successful charge but *before* "mark paid" leaves a paid order shown as
  `PENDING`. The production answer is an idempotency key sent to the provider plus a
  reconciliation job for stale `PENDING` orders. That is outside this study, but anyone
  shipping this fix must own it.

## Limits of this study

- **One machine.** Generator, shop and database share 10 cores, though under separate CPU
  limits. The absolute numbers belong to this machine; the ratios and the shape of the curves
  are what carry over.
- **No variance in the provider.** It answers in exactly 100 ms. Real providers have tails,
  and a tail makes the bug worse, since the hold time becomes the provider's p99.
- **Short steps.** At 25 s per step this shows where the system bends, not how it behaves for
  an hour. A soak test is a different study.
- **Run twice.** Both runs gave the same picture within a few percent (pool 5 peaked at 50.7
  and 50.6/s, pool 20 at 194.8 and 192.9/s). This page quotes the second run.

## Reproduce

```bash
./gradlew :sut:bootJar && docker compose -f infra/compose.yml up -d --build --wait
scripts/study-01.sh                   # three variants, ~15 min; writes results/
python3 -I scripts/chart-01.py        # redraws scaling.svg from results/*.json
```

Watch it live in Grafana (<http://127.0.0.1:3000>, "Performance lab"): the client row shows
what k6 saw, and the shop row shows the pool, the wait and the busy threads that explain it.
