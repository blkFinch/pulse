#!/usr/bin/env bash
set -euo pipefail

# Verification only. Uses a fresh disposable PKCS12 in a temp directory; it never
# reads a production keystore and cannot sign a real release. Safe for CI and
# local use, with no release credentials required to run it.
repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
temp_dir="$(mktemp -d)"
cleanup() {
    local status=$?
    rm -rf "$temp_dir"
    if [[ $status -eq 0 ]]; then
        echo "Release signing verification succeeded."
    else
        echo "Release signing verification failed (exit $status)." >&2
    fi
}
trap cleanup EXIT
cd "$repo_root"

strip_signing_env=(env -u PULSE_KEYSTORE_PATH -u PULSE_KEY_ALIAS -u PULSE_KEYSTORE_PASSWORD -u PULSE_KEY_PASSWORD)

# 1. Release configuration must fail clearly when credentials are absent, with no
#    debug fallback. Debug builds, unit tests and lint keep working without them.
if "${strip_signing_env[@]}" ./gradlew --no-daemon :app:assembleRelease >"$temp_dir/missing.log" 2>&1; then
    echo "ERROR: release build succeeded without signing credentials." >&2
    exit 1
fi
if ! grep -q "PULSE_KEYSTORE_PATH is required for release signing" "$temp_dir/missing.log"; then
    echo "ERROR: release build without credentials did not report a clear missing-credential error." >&2
    cat "$temp_dir/missing.log" >&2
    exit 1
fi
echo "Missing-credential release failure is clear."

# 2. Positive path: sign a release build with a fresh disposable keystore.
export PULSE_KEYSTORE_PATH="$temp_dir/test-signing.p12"
export PULSE_KEY_ALIAS="pulse-ci-test"
PULSE_KEYSTORE_PASSWORD="$(od -An -N24 -tx1 /dev/urandom | tr -d ' \n')"
export PULSE_KEYSTORE_PASSWORD
export PULSE_KEY_PASSWORD="$PULSE_KEYSTORE_PASSWORD"

keytool -genkeypair \
    -keystore "$PULSE_KEYSTORE_PATH" \
    -storetype PKCS12 \
    -alias "$PULSE_KEY_ALIAS" \
    -keyalg RSA \
    -keysize 2048 \
    -validity 2 \
    -dname "CN=Pulse CI Verification, OU=CI, O=Pulse, C=US" \
    -storepass "$PULSE_KEYSTORE_PASSWORD" \
    -keypass "$PULSE_KEY_PASSWORD" \
    -noprompt >/dev/null 2>&1

./gradlew --no-daemon :app:assembleRelease

apk="$repo_root/app/build/outputs/apk/release/app-release.apk"
if [[ ! -f "$apk" ]]; then
    apk="$repo_root/app/build/outputs/apk/release/app-release-unsigned.apk"
fi
if [[ ! -f "$apk" ]]; then
    echo "ERROR: no release APK was produced." >&2
    exit 1
fi

# 3. Locate SDK tools from ANDROID_HOME, ANDROID_SDK_ROOT or local.properties.
android_home="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$android_home" && -f "$repo_root/local.properties" ]]; then
    android_home="$(sed -n 's/^sdk.dir=//p' "$repo_root/local.properties")"
fi
if [[ -z "$android_home" ]]; then
    echo "ERROR: set ANDROID_HOME or ANDROID_SDK_ROOT (or add sdk.dir to local.properties)." >&2
    exit 1
fi
apksigner="$(ls "$android_home"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -1)"
aapt2="$(ls "$android_home"/build-tools/*/aapt2 2>/dev/null | sort -V | tail -1)"
if [[ -z "$apksigner" ]]; then
    echo "ERROR: apksigner not found under $android_home/build-tools." >&2
    exit 1
fi

# 4. The APK must be signed by the disposable certificate.
normalize() { tr 'A-F' 'a-f' <<<"$1" | tr -d ' :'; }
keystore_digest="$(keytool -list -v -keystore "$PULSE_KEYSTORE_PATH" -storepass "$PULSE_KEYSTORE_PASSWORD" -alias "$PULSE_KEY_ALIAS" | sed -n 's/.*SHA256: *//p' | head -1)"
apk_digest="$("$apksigner" verify --print-certs "$apk" | sed -n 's/.*SHA-256 digest: *//p' | head -1)"
if [[ -z "$keystore_digest" || -z "$apk_digest" ]]; then
    echo "ERROR: could not read certificate digests." >&2
    exit 1
fi
if [[ "$(normalize "$keystore_digest")" != "$(normalize "$apk_digest")" ]]; then
    echo "ERROR: APK signer does not match the disposable keystore certificate." >&2
    echo "  keystore SHA-256: $keystore_digest" >&2
    echo "  APK signer SHA-256: $apk_digest" >&2
    exit 1
fi
echo "APK signer matches the disposable certificate (SHA-256 $(normalize "$apk_digest"))."

# 5. Permanent release application ID and version, plus the signing scheme used.
if [[ -n "$aapt2" ]]; then
    "$aapt2" dump badging "$apk" | sed -n 's/^\(package:.*\)$/\1/p' | head -1
fi
"$apksigner" verify --verbose "$apk" | sed -n '/^Verified using/,/^Verifies/p'

echo "Release signing verification complete for $(basename "$apk")."
