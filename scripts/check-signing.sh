#!/usr/bin/env bash
# W-002: checks that the phone and watch debug APKs are signed with the same certificate.
#
# The Wear Data Layer only delivers messages between apps with the same package and the same signing certificate, so
# a mismatch means the watch's batches never reach the phone (and no error says why). Both debug builds read the Gradle
# property `thelpy.debugKeystore` (build-logic DebugSigning.kt); without it both use the default debug keystore.
#
# Builds :app:assembleRemoteDebug and :wear:assembleSimDebug, runs `apksigner verify --print-certs` on both APKs and
# compares the SHA-256 certificate digests.
#
# Usage: ./scripts/check-signing.sh [extra Gradle args, e.g. -Pthelpy.debugKeystore=/path/to/thelpy-debug.keystore]
# Exit:  0 MATCH, 1 DIFFERENT, 2 build or tool error.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

fail() {
  echo "check-signing: $*" >&2
  exit 2
}

sdk_dir() {
  if [[ -n "${ANDROID_HOME:-}" ]]; then
    echo "$ANDROID_HOME"
  elif [[ -n "${ANDROID_SDK_ROOT:-}" ]]; then
    echo "$ANDROID_SDK_ROOT"
  elif [[ -f local.properties ]]; then
    # sdk.dir=C\:\\Users\\... in local.properties: unescape it.
    sed -n 's/^sdk\.dir=//p' local.properties | sed 's/\\:/:/g; s/\\\\/\//g' | tail -n 1
  fi
}

# Prints the command to run apksigner (newest build-tools first), one word per line.
find_apksigner() {
  local sdk
  sdk="$(sdk_dir)"
  [[ -n "$sdk" && -d "$sdk/build-tools" ]] || fail "no Android SDK build-tools; set ANDROID_HOME"
  local java="java"
  if [[ -n "${JAVA_HOME:-}" ]]; then java="$JAVA_HOME/bin/java"; fi
  local version dir
  while read -r version; do
    dir="$sdk/build-tools/$version"
    if [[ -f "$dir/lib/apksigner.jar" ]]; then
      printf '%s\n' "$java" "-jar" "$dir/lib/apksigner.jar"
      return
    elif [[ -x "$dir/apksigner" ]]; then
      printf '%s\n' "$dir/apksigner"
      return
    fi
  done < <(ls -1 "$sdk/build-tools" | sort -rV)
  fail "apksigner not found in $sdk/build-tools"
}

# The single APK in a Gradle output directory.
find_apk() {
  local dir="$1" apk
  apk="$(find "$dir" -maxdepth 1 -name '*.apk' 2>/dev/null | head -n 1)"
  [[ -n "$apk" ]] || fail "no APK in $dir"
  echo "$apk"
}

# SHA-256 digest(s) of the signer certificate(s), sorted and joined with commas.
cert_digest() {
  local apk="$1" output digest
  output="$("${APKSIGNER[@]}" verify --print-certs "$apk")" || fail "apksigner verify failed for $apk"
  # "Signer #1 certificate SHA-256 digest: ..." (older apksigner) or "V2 Signer: certificate SHA-256 digest: ...".
  digest="$(printf '%s\n' "$output" | tr -d '\r' |
    sed -En 's/^(V[0-9.]+ )?Signer( #[0-9]+)?:? certificate SHA-256 digest: *([0-9a-f]+)$/\3/p' |
    sort -u | paste -sd, -)"
  [[ -n "$digest" ]] || fail "no SHA-256 certificate digest in apksigner output for $apk"
  echo "$digest"
}

mapfile -t APKSIGNER < <(find_apksigner)
[[ ${#APKSIGNER[@]} -gt 0 ]] || exit 2

./gradlew :app:assembleRemoteDebug :wear:assembleSimDebug "$@" || fail "build failed"

APP_APK="$(find_apk app/build/outputs/apk/remote/debug)"
WEAR_APK="$(find_apk wear/build/outputs/apk/sim/debug)"
APP_DIGEST="$(cert_digest "$APP_APK")"
WEAR_DIGEST="$(cert_digest "$WEAR_APK")"

echo "app  (${APP_APK#"$ROOT"/}): $APP_DIGEST"
echo "wear (${WEAR_APK#"$ROOT"/}): $WEAR_DIGEST"
if [[ "$APP_DIGEST" == "$WEAR_DIGEST" ]]; then
  echo "MATCH"
  exit 0
fi
echo "DIFFERENT"
exit 1
