#!/usr/bin/env bash
# W-013: helper for the Galaxy Watch device checks in docs/agent/WEAR_DEVICE_CHECKS.md.
#
# Wraps the adb and Gradle commands of the checklist so they run the same way in Git Bash on Windows and on
# macOS/Linux. It never handles secrets: the pairing code is typed into adb's own prompt.
#
# Usage: ./scripts/wear-device.sh [-s <serial>] <command> [args]
#   The watch is chosen with -s <serial> or the ANDROID_SERIAL environment variable (e.g. 192.168.1.40:41235, as
#   `adb devices` lists it). Without either, adb uses the only connected device.
# Run `./scripts/wear-device.sh help` for the commands.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

readonly PACKAGE="pl.thelpy.app"
readonly BATTERY_DIR="build/wear-battery"

fail() {
  echo "wear-device: $*" >&2
  exit 1
}

usage() {
  cat <<'EOF'
Usage: ./scripts/wear-device.sh [-s <serial>] <command> [args]

Target: -s <serial> or ANDROID_SERIAL (as `adb devices` lists the watch, e.g. 192.168.1.40:41235).

Commands:
  pair <ip:port>       adb pair with the watch (Wireless debugging -> Pair new device: use the pairing
                       ip:port shown there; adb then asks for the 6-digit code)
  connect <ip:port>    adb connect to the watch (Wireless debugging screen: the ip:port above the pairing entry)
  devices              adb devices -l
  install-sim          ./gradlew :wear:installSimDebug on the target (simulated sensors)
  install-samsung      ./gradlew :wear:installSamsungDebug on the target (needs wear/libs/*.aar)
  logs [-d] [regex]    adb logcat of the running Thelpy app on the target; -d dumps and exits,
                       regex filters lines (logcat -e), e.g.  logs 'PhoneLink|Outbox|Ack'
  battery-reset        adb shell dumpsys batterystats --reset (start of a battery run)
  battery-report       adb shell dumpsys batterystats --charged pl.thelpy.app, saved to
                       build/wear-battery/batterystats-<serial>-<timestamp>.txt, with a short summary
  help                 this text
EOF
}

# Converts a Windows path (C:\Users\...) to a POSIX one in Git Bash; leaves other paths unchanged.
posix_path() {
  if command -v cygpath >/dev/null 2>&1; then
    cygpath -u "$1"
  else
    echo "$1"
  fi
}

sdk_dir() {
  if [[ -n "${ANDROID_HOME:-}" ]]; then
    posix_path "$ANDROID_HOME"
  elif [[ -n "${ANDROID_SDK_ROOT:-}" ]]; then
    posix_path "$ANDROID_SDK_ROOT"
  elif [[ -f local.properties ]]; then
    # sdk.dir=C\:\\Users\\... in local.properties: unescape it.
    local dir
    dir="$(sed -n 's/^sdk\.dir=//p' local.properties | sed 's/\\:/:/g; s/\\\\/\//g' | tr -d '\r' | tail -n 1)"
    [[ -n "$dir" ]] && posix_path "$dir"
  fi
}

find_adb() {
  local sdk candidate
  sdk="$(sdk_dir || true)"
  if [[ -n "$sdk" ]]; then
    for candidate in "$sdk/platform-tools/adb" "$sdk/platform-tools/adb.exe"; do
      if [[ -f "$candidate" ]]; then
        echo "$candidate"
        return
      fi
    done
  fi
  if command -v adb >/dev/null 2>&1; then
    command -v adb
    return
  fi
  fail "adb not found; set ANDROID_HOME to the Android SDK (platform-tools/adb) or put adb on the PATH"
}

# adb reads ANDROID_SERIAL itself, so this targets the watch chosen with -s or the environment.
adb_run() {
  "$ADB" "$@"
}

require_device() {
  adb_run get-state >/dev/null 2>&1 ||
    fail "no watch ${ANDROID_SERIAL:+$ANDROID_SERIAL }reachable over adb (or several devices: use -s <serial>); run connect first"
}

require_arg() {
  [[ -n "${2:-}" ]] || fail "$1 needs <ip:port>, e.g. $1 192.168.1.40:41235"
}

target_label() {
  local serial="${ANDROID_SERIAL:-}"
  if [[ -z "$serial" ]]; then
    serial="$(adb_run get-serialno 2>/dev/null | tr -d '\r' || true)"
  fi
  [[ -n "$serial" && "$serial" != "unknown" ]] || serial="device"
  # ip:port and other characters are not valid in Windows file names.
  echo "${serial//[^A-Za-z0-9._-]/_}"
}

app_pid() {
  adb_run shell pidof -s "$PACKAGE" 2>/dev/null | tr -d '\r' || true
}

gradle() {
  [[ -x ./gradlew || -f ./gradlew ]] || fail "gradlew not found in $ROOT"
  ./gradlew "$@"
}

cmd_logs() {
  local dump=()
  if [[ "${1:-}" == "-d" ]]; then
    dump=(-d)
    shift
  fi
  local pid
  pid="$(app_pid)"
  [[ -n "$pid" ]] || fail "$PACKAGE is not running on the target; open Thelpy on the watch (or turn on collection) first"
  local filter=()
  if [[ -n "${1:-}" ]]; then filter=(-e "$1"); fi
  echo "wear-device: logcat of $PACKAGE (pid $pid)${1:+, filter: $1}" >&2
  # ${a[@]+"${a[@]}"}: empty arrays under `set -u` in bash 3.2 (macOS).
  adb_run logcat ${dump[@]+"${dump[@]}"} --pid="$pid" ${filter[@]+"${filter[@]}"}
}

cmd_battery_report() {
  mkdir -p "$BATTERY_DIR"
  local file
  file="$BATTERY_DIR/batterystats-$(target_label)-$(date +%Y%m%d-%H%M%S).txt"
  {
    echo "# wear-device battery-report $(date '+%Y-%m-%d %H:%M:%S %z')"
    echo "# dumpsys battery"
    adb_run shell dumpsys battery | tr -d '\r'
    echo
    echo "# dumpsys batterystats --charged $PACKAGE"
    adb_run shell dumpsys batterystats --charged "$PACKAGE" | tr -d '\r'
  } >"$file"
  echo "Saved $file"
  echo "--- summary (see WEAR_DEVICE_CHECKS.md, battery test) ---"
  grep -E -i "^ *level:|Time on battery|Discharge:|Estimated power use|Computed drain|Wake lock|Wakeup alarm|Bluetooth|Uid u0a[0-9]+:" \
    "$file" | head -n 40 || echo "(no summary lines found; open the file)"
}

ADB=""
while [[ $# -gt 0 ]]; do
  case "$1" in
    -s)
      [[ -n "${2:-}" ]] || fail "-s needs a serial"
      export ANDROID_SERIAL="$2"
      shift 2
      ;;
    -h | --help)
      usage
      exit 0
      ;;
    *) break ;;
  esac
done

command="${1:-help}"
shift || true

case "$command" in
  help | "")
    usage
    ;;
  pair)
    require_arg pair "${1:-}"
    ADB="$(find_adb)"
    adb_run pair "$1"
    ;;
  connect)
    require_arg connect "${1:-}"
    ADB="$(find_adb)"
    adb_run connect "$1"
    adb_run devices -l
    ;;
  devices)
    ADB="$(find_adb)"
    adb_run devices -l
    ;;
  install-sim)
    gradle :wear:installSimDebug
    ;;
  install-samsung)
    compgen -G "wear/libs/*.aar" >/dev/null ||
      fail "no Samsung Health Sensor SDK in wear/libs/ (expected wear/libs/samsung-health-sensor-api-1.4.1.aar, never committed); copy it there, or use install-sim"
    gradle :wear:installSamsungDebug
    ;;
  logs)
    ADB="$(find_adb)"
    require_device
    cmd_logs "$@"
    ;;
  battery-reset)
    ADB="$(find_adb)"
    require_device
    adb_run shell dumpsys batterystats --reset
    echo "Battery stats reset at $(date '+%Y-%m-%d %H:%M:%S'); unplug the watch now and note its battery level."
    ;;
  battery-report)
    ADB="$(find_adb)"
    require_device
    cmd_battery_report
    ;;
  *)
    usage >&2
    fail "unknown command: $command"
    ;;
esac
