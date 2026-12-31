#!/usr/bin/env bash
set -euo pipefail

# Verification only. Uses a fresh disposable PKCS12 in a temp directory and an
# isolated copy of the tracked checkout, so it never reads a production keystore,
# cannot sign a real release, and never writes to the production checkout's
# build outputs. Safe for CI and local use, with no release credentials required.
repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
temp_dir="$(mktemp -d)"

# Never inherit real signing configuration from the caller. Only the disposable
# keystore created below is exported for the positive build.
unset PULSE_KEYSTORE_PATH PULSE_KEY_ALIAS PULSE_KEYSTORE_PASSWORD PULSE_KEY_PASSWORD

# Snapshot existing production release outputs so every exit path can prove they
# were not modified or created by this verification.
snapshot_dir() {
    local dir="$1"
    [[ -d "$dir" ]] || return 0
    (
        cd "$dir"
        LC_ALL=C find . -type f -print0 | LC_ALL=C sort -z | xargs -0 -r sha256sum
    )
}

production_release_dir="$repo_root/app/build/outputs/apk/release"
production_apk="$production_release_dir/app-release.apk"
production_snapshot_before="$(snapshot_dir "$production_release_dir")"
production_apk_digest_before=""
if [[ -f "$production_apk" ]]; then
    production_apk_digest_before="$(sha256sum "$production_apk" | awk '{print $1}')"
fi

cleanup() {
    local status=$?
    trap - EXIT
    set +e

    local production_snapshot_after
    production_snapshot_after="$(snapshot_dir "$production_release_dir")"
    if [[ "$production_snapshot_after" != "$production_snapshot_before" ]]; then
        echo "ERROR: production release output changed during verification: $production_release_dir" >&2
        if [[ -n "$production_apk_digest_before" && -f "$production_apk" ]]; then
            echo "  before SHA-256: $production_apk_digest_before" >&2
            echo "  after  SHA-256: $(sha256sum "$production_apk" | awk '{print $1}')" >&2
        fi
        if [[ $status -eq 0 ]]; then
            status=1
        fi
    elif [[ -n "$production_apk_digest_before" ]]; then
        echo "Existing production APK unchanged (SHA-256 $production_apk_digest_before)."
    fi

    rm -rf "$temp_dir"
    if [[ $status -eq 0 ]]; then
        echo "Release signing verification succeeded."
    else
        echo "Release signing verification failed (exit $status)." >&2
    fi
    exit "$status"
}
trap cleanup EXIT
cd "$repo_root"

# Resolve the Android SDK before building, because the isolated copy does not
# include the untracked local.properties file.
android_home="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$android_home" && -f "$repo_root/local.properties" ]]; then
    android_home="$(sed -n 's/^sdk\.dir=//p' "$repo_root/local.properties" | head -1)"
fi
if [[ -z "$android_home" ]]; then
    echo "ERROR: set ANDROID_HOME or ANDROID_SDK_ROOT (or add sdk.dir to local.properties)." >&2
    exit 1
fi
export ANDROID_HOME="$android_home"
apksigner="$(find "$android_home/build-tools" -maxdepth 2 -type f -name apksigner 2>/dev/null | sort -V | tail -1 || true)"
aapt2="$(find "$android_home/build-tools" -maxdepth 2 -type f -name aapt2 2>/dev/null | sort -V | tail -1 || true)"
if [[ -z "$apksigner" ]]; then
    echo "ERROR: apksigner not found under $android_home/build-tools." >&2
    exit 1
fi
if [[ -z "$aapt2" ]]; then
    echo "ERROR: aapt2 not found under $android_home/build-tools." >&2
    exit 1
fi

if [[ -f "$production_apk" ]]; then
    echo "Found existing production release APK; it will be compared before and after verification (SHA-256 $production_apk_digest_before)."
else
    echo "No pre-existing production release APK found; preservation logic will be exercised with a disposable fixture only (no real artifact is tested)."
    fixture_release_dir="$temp_dir/preservation-fixture/app/build/outputs/apk/release"
    mkdir -p "$fixture_release_dir"
    printf 'disposable preservation fixture\n' >"$fixture_release_dir/app-release.apk"
    fixture_before="$(snapshot_dir "$fixture_release_dir")"
    if [[ -z "$fixture_before" ]]; then
        echo "ERROR: preservation fixture snapshot was empty." >&2
        exit 1
    fi
    if [[ "$(snapshot_dir "$fixture_release_dir")" != "$fixture_before" ]]; then
        echo "ERROR: preservation fixture changed without modification." >&2
        exit 1
    fi
    printf 'tampered disposable fixture\n' >"$fixture_release_dir/app-release.apk"
    if [[ "$(snapshot_dir "$fixture_release_dir")" == "$fixture_before" ]]; then
        echo "ERROR: preservation check failed to detect a changed fixture." >&2
        exit 1
    fi
    echo "Preservation check passed for unchanged fixture and detected a modified fixture."
fi

# Build from an isolated copy of the tracked working tree. The copy has no .git,
# no local.properties and no existing build outputs, so all Gradle artifacts stay
# inside temp_dir even for failed builds.
work_dir="$temp_dir/checkout"
mkdir -p "$work_dir"
if ! git -C "$repo_root" ls-files -z | tar --null -C "$repo_root" -cf - -T - | tar -xf - -C "$work_dir"; then
    echo "ERROR: failed to create isolated verification checkout." >&2
    exit 1
fi
cd "$work_dir"

strip_signing_env=(env -u PULSE_KEYSTORE_PATH -u PULSE_KEY_ALIAS -u PULSE_KEYSTORE_PASSWORD -u PULSE_KEY_PASSWORD)

# 1. Release configuration must fail clearly when credentials are absent, with no
#    debug fallback and no release artifact. Debug builds, unit tests and lint
#    keep working without them.
if "${strip_signing_env[@]}" ./gradlew --no-daemon :app:assembleRelease >"$temp_dir/missing.log" 2>&1; then
    echo "ERROR: release build succeeded without signing credentials." >&2
    exit 1
fi
if ! grep -q "PULSE_KEYSTORE_PATH is required for release signing" "$temp_dir/missing.log"; then
    echo "ERROR: release build without credentials did not report a clear missing-credential error." >&2
    cat "$temp_dir/missing.log" >&2
    exit 1
fi
if [[ -e "$work_dir/app/build/outputs/apk/release/app-release.apk" || -e "$work_dir/app/build/outputs/apk/release/app-release-unsigned.apk" ]]; then
    echo "ERROR: failed release build without credentials produced a release APK." >&2
    exit 1
fi
echo "Missing-credential release failure is clear and produced no release APK."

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

apk="$work_dir/app/build/outputs/apk/release/app-release.apk"
if [[ ! -f "$apk" ]]; then
    apk="$work_dir/app/build/outputs/apk/release/app-release-unsigned.apk"
fi
if [[ ! -f "$apk" ]]; then
    echo "ERROR: no release APK was produced." >&2
    exit 1
fi

# 3. The APK must be signed by the disposable certificate.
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

# 4. The release APK must keep the permanent application ID and the version code
#    from the checked-in build configuration.
expected_application_id="$(sed -n 's/^[[:space:]]*applicationId[[:space:]]*=[[:space:]]*"\([^"]*\)".*/\1/p' "$work_dir/app/build.gradle.kts" | head -1)"
if [[ "$expected_application_id" != "com.blkfinch.pulse" ]]; then
    echo "ERROR: checked-in release applicationId must be com.blkfinch.pulse (found '${expected_application_id}')." >&2
    exit 1
fi
expected_version_code="$(sed -n 's/^[[:space:]]*versionCode[[:space:]]*=[[:space:]]*\([0-9][0-9]*\).*/\1/p' "$work_dir/app/build.gradle.kts" | head -1)"
if [[ ! "$expected_version_code" =~ ^[1-9][0-9]*$ ]]; then
    echo "ERROR: could not read a positive versionCode from app/build.gradle.kts." >&2
    exit 1
fi
package_line="$("$aapt2" dump badging "$apk" | sed -n '1p')"
if [[ "$package_line" != "package: name='com.blkfinch.pulse' versionCode='${expected_version_code}' "* ]]; then
    echo "ERROR: release APK application ID or version code does not match the checked-in configuration." >&2
    echo "  expected: package com.blkfinch.pulse, versionCode $expected_version_code" >&2
    echo "  actual:   $package_line" >&2
    exit 1
fi
echo "Release APK package is exactly com.blkfinch.pulse with configured versionCode $expected_version_code."
echo "$package_line"

# 5. Report the signing scheme used.
"$apksigner" verify --verbose "$apk" | sed -n '/^Verified using/,/^Verifies/p'

echo "Release signing verification complete for $(basename "$apk") in an isolated workspace."
