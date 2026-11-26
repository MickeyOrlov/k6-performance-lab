# k6 performance lab

A small shop with **deliberately planted, switchable bottlenecks**, a pinned observability
stack, and **performance studies written up like engineering investigations**: a hypothesis,
a workload model, the run, what the client and the server saw, the fix, the numbers before
and after.

The point is not the shop. It is the method: modelling load so it shows the problem instead
of hiding it, predicting a limit before measuring it, and proving the cause on the server side
rather than guessing from client latency.

## Studies

| # | Question | Finding |
|---|---|---|
| [01](studies/01-connection-pool/README.md) | Where does checkout stop scaling, and why does the catalogue suffer with it? | A payment call inside the transaction held each connection for 100 ms: 5 connections → ~50 orders/s, predicted by Little's law before the run and confirmed within 10%. The catalogue, which never calls the provider, went from 3 ms to 17 s p95. Fix: 300 orders/s at p95 104 ms on the same pool. |

## What is in the box

```
sut/      the shop: Spring Boot 3.5, Java 21, Postgres, an external payment provider
infra/    Docker Compose: Postgres, WireMock (payment provider), Prometheus, Grafana, k6
k6/       TypeScript k6 scripts: lib/ (API, staircase, report), tests/, studies/
studies/  one folder per study: the write-up and the raw k6 summaries it quotes
scripts/  k6.sh runs a script in the lab network; study-NN.sh reproduces a study
```

| Piece | Version | Why it is here |
|---|---|---|
| k6 | 2.3.0 (container, pinned by digest) | the load generator; TypeScript runs natively |
| Prometheus | 3.15.1 | receives k6 metrics (remote write, native histograms) and scrapes the shop |
| Grafana | 13.3.0 | one provisioned dashboard: the client view next to the server view |
| WireMock | 3.13.1 | the payment provider, with a fixed 100 ms delay and async responses |
| Postgres | 17.7 | the shop's database, fresh for every study variant |

Every container has CPU and memory limits, the load generator included: a generator that
runs out of CPU measures itself, not the system under test.

## Run it

Needs Docker and a JDK (Gradle provisions Java 21 itself).

```bash
./gradlew :sut:test :sut:bootJar               # build the shop; tests run against real Postgres
docker compose -f infra/compose.yml up -d --build --wait
scripts/k6.sh tests/smoke.ts                   # every endpoint answers, under a trickle
scripts/study-01.sh                            # reproduce study 01 (~15 min)
```

Grafana: <http://127.0.0.1:3000> (anonymous, read-only). Prometheus: <http://127.0.0.1:9090>.
Type-check the k6 scripts with `npm --prefix k6 install && npm --prefix k6 run typecheck`.

## Bottleneck switches

| Variable | Default | Effect |
|---|---|---|
| `LAB_POOL_SIZE` | 5 | Hikari connection pool size |
| `LAB_PAYMENT_IN_TRANSACTION` | `true` | call the payment provider inside the order transaction (study 01) |
| `LAB_POOL_TIMEOUT_MS` | 5000 | how long a request waits for a connection before a 503 |

## Conventions of the k6 code

- **Open workload model** for studies (`*-arrival-rate` executors): arrivals do not wait for
  the system, so a slow system is not quietly offered less load.
- Every request has a fixed `name` tag: metrics group by endpoint, not by URL.
- Staircase studies tag each sample with its step, so the summary reports every step on its
  own instead of one average over the whole run (`k6/lib/steps.ts`).
- Thresholds state the service level; a study reads its per-step table, not only the verdict.
- Results are k6's own numbers (`handleSummary` JSON): nothing is recomputed.
