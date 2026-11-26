#!/usr/bin/env bash
# Runs a k6 script inside the lab network with remote write to Prometheus.
#   scripts/k6.sh tests/smoke.ts
#   VARIANT=pool-20 scripts/k6.sh studies/01-connection-pool.ts
set -euo pipefail
cd "$(dirname "$0")/.."
script="${1:?usage: scripts/k6.sh <script under k6/> [k6 run flags...]}"
shift
exec docker compose -f infra/compose.yml run --rm \
  -e VARIANT="${VARIANT:-adhoc}" \
  -e K6_PROMETHEUS_RW_LABELS="study=${STUDY:-none},variant=${VARIANT:-adhoc}" \
  k6 run -o experimental-prometheus-rw "$@" "$script"
