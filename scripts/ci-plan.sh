#!/usr/bin/env bash
# Checks that scripts/ci-jobs.txt covers the gate (scripts/verify-tasks.txt) exactly: every gate task in exactly one
# CI job, no task outside the gate. Prints the CI job matrix as JSON on success:
#   {"include":[{"job":"static","tasks":"spotlessCheck ..."}, ...]}
# Usage: bash ./scripts/ci-plan.sh
set -euo pipefail
cd "$(dirname "$0")/.."

strip() { tr -d '\r' < "$1" | sed -e 's/#.*//' -e 's/[[:space:]]*$//' | sed '/^[[:space:]]*$/d'; }

gate=$(strip scripts/verify-tasks.txt | tr -d ' \t' | sort)
jobs=$(strip scripts/ci-jobs.txt)

assigned=$(echo "$jobs" | cut -d: -f2- | tr ' ' '\n' | sed '/^$/d' | sort)
duplicates=$(echo "$assigned" | uniq -d)
missing=$(comm -23 <(echo "$gate") <(echo "$assigned" | uniq))
extra=$(comm -13 <(echo "$gate") <(echo "$assigned" | uniq))

status=0
[[ -n "$duplicates" ]] && { echo "ci-plan: in more than one job: $(echo $duplicates)" >&2; status=1; }
[[ -n "$missing" ]] && { echo "ci-plan: gate tasks in no CI job (add them to scripts/ci-jobs.txt): $(echo $missing)" >&2; status=1; }
[[ -n "$extra" ]] && { echo "ci-plan: CI tasks not in the gate: $(echo $extra)" >&2; status=1; }
[[ $status -ne 0 ]] && exit 1

entries=""
while IFS= read -r line; do
  name="${line%%:*}"
  tasks="$(echo "${line#*:}" | xargs)"
  entries+="${entries:+,}{\"job\":\"$name\",\"tasks\":\"$tasks\"}"
done <<< "$jobs"
echo "{\"include\":[$entries]}"
