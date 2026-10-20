#!/usr/bin/env bash
# Thelpy autonomous build loop for Claude Code.
# Each iteration = fresh headless Claude Code session that does ONE task (docs/agent/LOOP.md),
# then this script verifies HEAD on a clean tree and decides whether to continue.
#
# Usage:  ./scripts/agent-loop.sh
# Env:    MAX_ITER=80  MAX_TURNS=250  ITER_TIMEOUT=5400  MODEL=  EFFORT=
#         PAUSE_AT_MILESTONES=1  PUSH_BRANCH=   (e.g. agent/mobile — pushes only green, clean iterations)
#         PERMISSION_ARGS="--permission-mode auto --permission-prompts none"
# Stop:   touch .agent/STOP   (finishes the current iteration, then exits)
#
# Portable: bash 3.2 (macOS) and GNU bash. On macOS install coreutils for `gtimeout`.
set -uo pipefail
cd "$(dirname "$0")/.."

MAX_ITER="${MAX_ITER:-80}"
MAX_TURNS="${MAX_TURNS:-250}"
ITER_TIMEOUT="${ITER_TIMEOUT:-5400}"
PAUSE_AT_MILESTONES="${PAUSE_AT_MILESTONES:-1}"
PUSH_BRANCH="${PUSH_BRANCH:-}"
PERMISSION_ARGS="${PERMISSION_ARGS:---permission-mode auto --permission-prompts none}"

PERM=(); read -r -a PERM <<< "$PERMISSION_ARGS"
EXTRA_ARGS=()
if [[ -n "${MODEL:-}" ]]; then EXTRA_ARGS+=(--model "$MODEL"); fi
if [[ -n "${EFFORT:-}" ]]; then EXTRA_ARGS+=(--effort "$EFFORT"); fi

ts() { date -u +%FT%TZ; }
die() { echo "agent-loop: $*" >&2; exit 1; }
need() { command -v "$1" >/dev/null 2>&1 || die "missing command: $1"; }

# ---------- preflight ----------
need claude; need git; need java
[[ -n "${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}" ]] || die "ANDROID_HOME is not set (Android SDK required)"
git config user.email >/dev/null || die "git user.email not set (git config user.email you@example.com)"
git config user.name  >/dev/null || die "git user.name not set"

mkdir -p .agent/logs
printf '*\n' > .agent/.gitignore            # harness state is never committed or stashed

if ! git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
  git init -q && git add -A && git commit -qm "chore: agent kit" || die "git init failed"
fi
git rev-parse HEAD >/dev/null 2>&1 || { git add -A && git commit -qm "chore: agent kit" || die "initial commit failed"; }

# Gradle wrapper is created by the human/harness, never by the agent (wrapper files are protected).
if [[ ! -f ./gradlew ]]; then
  if command -v gradle >/dev/null 2>&1; then
    echo "agent-loop: generating Gradle wrapper with $(gradle --version | grep -m1 Gradle)"
    gradle -q wrapper || die "gradle wrapper failed"
    git add gradlew gradlew.bat gradle/wrapper && git commit -qm "chore: gradle wrapper" || true
  else
    die "no ./gradlew and no 'gradle' on PATH — see AGENT_README.md (Gradle wrapper)"
  fi
fi
chmod +x ./gradlew scripts/*.sh 2>/dev/null || true

TIMEOUT_CMD=()
if command -v timeout >/dev/null 2>&1; then TIMEOUT_CMD=(timeout -k 60 "$ITER_TIMEOUT")
elif command -v gtimeout >/dev/null 2>&1; then TIMEOUT_CMD=(gtimeout -k 60 "$ITER_TIMEOUT")
else echo "agent-loop: WARNING no timeout/gtimeout — iterations are unbounded" >&2; fi

PROMPT="$(cat docs/agent/LOOP.md)"
PROTECTED=(scripts/agent-loop.sh scripts/verify.sh .claude)

log() { echo "$(ts) $*" | tee -a .agent/loop.log; }

# Leaves the tree clean so the gate always checks HEAD. Uncommitted work is stashed, never lost.
park_dirty_tree() {
  if [[ -n "$(git status --porcelain)" ]]; then
    git stash push -u -q -m "harness-wip $1 $(ts)" && log "dirty tree stashed as 'harness-wip $1'"
  fi
}

verify_head() {
  bash ./scripts/verify.sh > .agent/last-verify.log 2>&1
  local rc=$?
  echo "$rc" > .agent/last-verify.code
  return "$rc"
}

# Returns 0 if the agent changed protected files or removed gate entries since $1.
tampered() {
  local base="$1"
  if ! git diff --quiet "$base" HEAD -- ${PROTECTED[@]+"${PROTECTED[@]}"}; then
    log "TAMPER: protected harness files changed"; return 0
  fi
  if git diff "$base" HEAD -- scripts/verify-tasks.txt scripts/verify-tasks-fast.txt \
       | grep -E '^-[^-]' | grep -vE '^-\s*(help|#.*)?\s*$' | grep -q .; then
    log "TAMPER: entries removed from verify-tasks*.txt"; return 0
  fi
  return 1
}

progress_open() { grep -qE '\|\s*(todo|in_progress|blocked)\s*\|' docs/agent/PROGRESS.md; }

# ---------- initial gate ----------
park_dirty_tree "pre-loop"
verify_head; log "initial verify=$(cat .agent/last-verify.code)"

stall=0; red=0; blocked_streak=0
for ((i = 1; i <= MAX_ITER; i++)); do
  if [[ -f .agent/STOP ]]; then log "STOP file found"; break; fi

  before="$(git rev-parse HEAD)"
  rm -f .agent/status
  date +%s > .agent/iter-start
  log "iteration $i started at $(git rev-parse --short HEAD)"

  ${TIMEOUT_CMD[@]+"${TIMEOUT_CMD[@]}"} claude -p "$PROMPT" ${PERM[@]+"${PERM[@]}"} \
      --max-turns "$MAX_TURNS" --output-format stream-json --verbose --name "thelpy-loop-$i" \
      ${EXTRA_ARGS[@]+"${EXTRA_ARGS[@]}"} \
      > ".agent/logs/iter-$i.jsonl" 2> ".agent/logs/iter-$i.err"
  claude_rc=$?

  status="$(head -n1 .agent/status 2>/dev/null || echo NO_STATUS)"
  park_dirty_tree "iter-$i"
  after="$(git rev-parse HEAD)"
  committed=no; [[ "$before" != "$after" ]] && committed=yes

  if tampered "$before"; then
    log "iteration $i touched the gate or harness — stopping for human review (git diff $before HEAD)"
    break
  fi

  verify_head; verify_rc=$?
  log "iteration $i: status='$status' claude_rc=$claude_rc verify=$verify_rc committed=$committed"

  if [[ "$verify_rc" -eq 0 ]]; then red=0; else red=$((red + 1)); fi
  if [[ "$committed" == yes || "$status" == FIXED_BUILD* ]]; then stall=0; else stall=$((stall + 1)); fi
  if [[ "$status" == BLOCKED* ]]; then blocked_streak=$((blocked_streak + 1)); else blocked_streak=0; fi

  if [[ "$verify_rc" -eq 0 && "$committed" == yes && -n "$PUSH_BRANCH" ]]; then
    if git push -q origin "HEAD:refs/heads/$PUSH_BRANCH"; then log "pushed to $PUSH_BRANCH"; else log "push failed"; fi
  fi

  case "$status" in
    ALL_DONE*)
      if progress_open; then log "bogus ALL_DONE: PROGRESS.md still has open tasks — stopping"; else log "all tasks done"; fi
      break ;;
    NEEDS_HUMAN*) log "needs human: $status (see docs/agent/BLOCKERS.md)"; break ;;
    MILESTONE*)   if [[ "$PAUSE_AT_MILESTONES" == 1 ]]; then log "milestone reached, pausing for review"; break; fi ;;
  esac

  if (( red >= 3 )); then log "verify red for 3 iterations in a row — stopping"; break; fi
  if (( stall >= 3 )); then log "no progress for 3 iterations — stopping"; break; fi
  if (( blocked_streak >= 2 )); then log "2 tasks blocked in a row — likely environment problem, stopping"; break; fi
done

log "loop finished"
