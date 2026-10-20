#!/usr/bin/env bash
# Prism mock of the shared contract for the `remote` flavor (T-040).
#
#   ./scripts/mock-server.sh            # serve contracts/openapi.yaml examples on 127.0.0.1:4010 (Ctrl+C stops)
#   ./scripts/mock-server.sh --smoke    # start Prism, run the JVM smoke test (PrismSmokeTest) against it, stop
#   PORT=4011 ./scripts/mock-server.sh  # other port
#
# Prism serves the paths of the spec without the relative server URL (`/api/v1`), while the app calls
# `<BASE_URL>api/v1/...`. The script therefore serves a copy of the contract (build/prism/openapi.yaml) whose path
# keys carry the `/api/v1` prefix. The contract itself is never modified.
#
# remoteDebug against it (emulator: 10.0.2.2 is the host's loopback, allowed as cleartext in debug only):
#   ./scripts/mock-server.sh
#   ./gradlew installRemoteDebug                                   # default BASE_URL http://10.0.2.2:4010/
#   ./gradlew installRemoteDebug -Pthelpy.baseUrl=http://localhost:4010/   # device with `adb reverse tcp:4010 tcp:4010`
# Link with K7M4QX (Prism returns the contract examples; any code that matches the schema links).
set -euo pipefail

PRISM_VERSION="5.14.2"
PORT="${PORT:-4010}"
HOST="127.0.0.1"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SPEC="$ROOT/contracts/openapi.yaml"
OUT_DIR="$ROOT/build/prism"
SERVED_SPEC="$OUT_DIR/openapi.yaml"

if ! command -v npx >/dev/null 2>&1; then
  echo "npx not found: install Node.js (npm) to run Prism." >&2
  exit 2
fi

mkdir -p "$OUT_DIR"
# Prefix every path key (two-space indented "/..." directly under `paths:`) with /api/v1.
awk '
  /^[^ #]/ { in_paths = ($0 ~ /^paths:/) }
  in_paths && /^  \// { sub(/^  \//, "  /api/v1/") }
  { print }
' "$SPEC" >"$SERVED_SPEC"

run_prism() {
  npx --yes "@stoplight/prism-cli@$PRISM_VERSION" mock "$SERVED_SPEC" -h "$HOST" -p "$PORT"
}

if [[ "${1:-}" != "--smoke" ]]; then
  run_prism
  exit 0
fi

LOG="$OUT_DIR/prism.log"
run_prism >"$LOG" 2>&1 &
PRISM_PID=$!

stop_prism() {
  kill "$PRISM_PID" 2>/dev/null || true
  # On Windows (Git Bash) npx starts a native node child that survives the kill: stop the port's listener.
  if command -v taskkill >/dev/null 2>&1; then
    local pid
    for pid in $(netstat -ano 2>/dev/null | awk -v p=":$PORT" '$2 ~ p"$" && $4 == "LISTENING" { print $5 }' | sort -u); do
      taskkill //PID "$pid" //F >/dev/null 2>&1 || true
    done
  fi
}
trap stop_prism EXIT

for _ in $(seq 1 120); do
  if curl -s -o /dev/null -m 2 "http://$HOST:$PORT/"; then
    break
  fi
  if ! kill -0 "$PRISM_PID" 2>/dev/null; then
    echo "Prism exited early, see $LOG" >&2
    exit 1
  fi
  sleep 1
done

cd "$ROOT"
./gradlew :core:network:testDebugUnitTest --tests "pl.thelpy.core.network.PrismSmokeTest" --rerun \
  "-Pthelpy.prismUrl=http://$HOST:$PORT/"
