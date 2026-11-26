#!/usr/bin/env bash
# Study 01: the same staircase against three builds of the shop.
#   bug-pool-5    payment call inside the transaction, pool of 5 (the planted bottleneck)
#   bug-pool-20   same code, pool of 20 (the "just add connections" fix)
#   fixed-pool-5  payment call outside the transaction, pool of 5 (the real fix)
# Each variant gets a fresh database and shop, a JVM warm-up, the study run, and a server-side
# readout from Prometheus over exactly the run's window. Results: studies/01-connection-pool/results.
set -euo pipefail
cd "$(dirname "$0")/.."
compose=(docker compose -f infra/compose.yml)
results=studies/01-connection-pool/results
prom=http://127.0.0.1:9090/api/v1/query
mkdir -p "$results"

query() { # query <promql> <eval time> -> first value, or "n/a"
  curl -s "$prom" --data-urlencode "query=$1" --data-urlencode "time=$2" \
    | python3 -c 'import json,sys; r=json.load(sys.stdin)["data"]["result"]; print(r[0]["value"][1] if r else "n/a")'
}

run_variant() {
  local variant=$1 pool=$2 in_tx=$3
  echo "== $variant (pool=$pool, payment in transaction=$in_tx)"
  LAB_POOL_SIZE=$pool LAB_PAYMENT_IN_TRANSACTION=$in_tx \
    "${compose[@]}" up -d --force-recreate --wait postgres shop >/dev/null
  STUDY=warmup VARIANT="warmup-$variant" scripts/k6.sh tests/smoke.ts --quiet >/dev/null

  local start end window code=0
  start=$(date +%s)
  # exit 99 = thresholds failed, expected for the broken variants; anything else is a real failure
  STUDY=01-connection-pool VARIANT=$variant scripts/k6.sh studies/01-connection-pool.ts --quiet || code=$?
  if [ "$code" -ne 0 ] && [ "$code" -ne 99 ]; then echo "k6 failed with exit $code"; exit "$code"; fi
  end=$(date +%s)
  readout "$variant" "$pool" "$code" "$start" "$end"
}

# readout <variant> <pool> <k6 exit> <start epoch> <end epoch>: the shop side of one run, from
# Prometheus, over exactly that window. Callable alone while Prometheus still holds the data:
#   scripts/study-01.sh readout bug-pool-5 5 99 1764085080 1764085305
readout() {
  local variant=$1 pool=$2 code=$3 start=$4 end=$5
  local window="$((end - start))s"
  local paid='max_over_time(sum(rate(http_server_requests_seconds_count{uri="/orders",status="201"}[20s]))['"$window"':2s])'
  {
    echo "#### $variant — shop side (Prometheus, whole run)"
    echo
    echo "| Measure | Value |"
    echo "|---|---:|"
    echo "| pool size | $pool |"
    echo "| k6 exit code (99 = thresholds failed) | $code |"
    echo "| peak paid orders/s (201s, 20 s rate) | $(query "$paid" "$end") |"
    echo "| max requests waiting for a connection | $(query "max_over_time(sum(hikaricp_connections_pending)[$window:2s])" "$end") |"
    # Hikari records usage in whole milliseconds: sub-millisecond transactions count as 0
    echo "| avg connection hold per use (s, 1 ms resolution) | $(query "sum(increase(hikaricp_connections_usage_seconds_sum[$window])) / sum(increase(hikaricp_connections_usage_seconds_count[$window]))" "$end") |"
    echo "| longest single hold (s) | $(query "max_over_time(sum(hikaricp_connections_usage_seconds_max)[$window:2s])" "$end") |"
    echo "| avg wait to get a connection (s) | $(query "sum(increase(hikaricp_connections_acquire_seconds_sum[$window])) / sum(increase(hikaricp_connections_acquire_seconds_count[$window]))" "$end") |"
    echo "| pool timeouts | $(query "sum(increase(hikaricp_connections_timeout_total[$window]))" "$end") |"
    echo "| max busy Tomcat threads (of 200) | $(query "max_over_time(sum(tomcat_threads_busy_threads)[$window:2s])" "$end") |"
    echo
    echo "Window: $(date -r "$start" '+%Y-%m-%d %H:%M:%S') – $(date -r "$end" '+%H:%M:%S')"
  } > "$results/$variant.server.md"
  cat "$results/$variant.server.md"
}

if [ "${1:-}" = readout ]; then
  shift
  readout "$@"
  exit
fi

run_variant bug-pool-5 5 true
run_variant bug-pool-20 20 true
run_variant fixed-pool-5 5 false
