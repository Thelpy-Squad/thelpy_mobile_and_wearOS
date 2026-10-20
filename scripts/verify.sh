#!/usr/bin/env bash
# Single quality gate for humans, CI and the agent loop. PROTECTED: the agent must not edit this file.
#
#   ./scripts/verify.sh                      full gate: tasks from scripts/verify-tasks.txt
#   ./scripts/verify.sh --fast               inner loop: tasks from scripts/verify-tasks-fast.txt
#   ./scripts/verify.sh --fast :core:data:testDebugUnitTest   fast list + extra Gradle tasks
#
# Fast mode relies on Gradle up-to-date checks and the build cache, so unchanged modules are skipped.
# The agent may only APPEND entries to the task lists (the harness rejects removals; `help` is the
# bootstrap placeholder and may be removed once real tasks exist).
set -euo pipefail
cd "$(dirname "$0")/.."

mode="full"
if [[ "${1:-}" == "--fast" ]]; then mode="fast"; shift; fi
list="scripts/verify-tasks.txt"
[[ "$mode" == "fast" ]] && list="scripts/verify-tasks-fast.txt"

if [[ ! -f ./gradlew ]]; then
  echo "verify: no Gradle wrapper (run ./scripts/agent-loop.sh or see AGENT_README.md)" >&2
  exit 1
fi

tasks=()
while IFS= read -r line; do
  line="${line%%#*}"; line="$(echo "$line" | tr -d '[:space:]')"
  [[ -n "$line" ]] && tasks+=("$line")
done < "$list"
for extra in "$@"; do tasks+=("$extra"); done

if [[ ${#tasks[@]} -eq 0 ]]; then
  echo "verify: $list is empty" >&2
  exit 1
fi

echo "verify ($mode): ${tasks[*]}"
bash ./gradlew --console=plain --continue --build-cache "${tasks[@]}"
echo "verify: OK"
