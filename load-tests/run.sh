#!/usr/bin/env bash
# Runs one k6 script of load-tests/ (BRK-1266) with the pinned k6 image, against the backend on
# localhost:8080, and keeps its summary in load-tests/results/. Exits non-zero when a threshold fails.
# Usage: load-tests/run.sh slo1-find-boats   (DURATION=30s for a shorter run; SOAK_DURATION for soak)
# BRK-3337: K6_NETWORK puts k6 in a Compose network instead of the host's, for a stack that publishes
# no port (the VM run, load-tests/compose.vm.yml); BASE_URL then names the backend service.
set -euo pipefail

script="${1:?usage: $0 <script name, e.g. slo1-find-boats>}"
dir="$(cd "$(dirname "$0")" && pwd)"
mkdir -p "$dir/results"

docker run --rm --network "${K6_NETWORK:-host}" \
  --user "$(id -u):$(id -g)" \
  --volume "$dir:/load-tests" \
  --env BASE_URL="${BASE_URL:-http://localhost:8080}" \
  --env DURATION="${DURATION:-}" \
  --env SOAK_DURATION="${SOAK_DURATION:-}" \
  "${K6_IMAGE:-grafana/k6:2.4.0}" run \
  --summary-export "/load-tests/results/$script.json" \
  "/load-tests/$script.js"
