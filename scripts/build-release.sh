#!/usr/bin/env bash
set -Eeuo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$SDK_ROOT" ]]; then
    echo "Set ANDROID_HOME or ANDROID_SDK_ROOT to an installed Android SDK." >&2
    exit 2
fi

BUILD_TOOLS="${ANDROID_BUILD_TOOLS:-36.0.0}"
APKSIGNER="$SDK_ROOT/build-tools/$BUILD_TOOLS/apksigner"
if [[ ! -x "$APKSIGNER" ]]; then
    echo "Missing apksigner: $APKSIGNER" >&2
    exit 2
fi

: "${TABQP_KEYSTORE_PATH:?Set TABQP_KEYSTORE_PATH to an existing persistent PKCS#12 keystore. No key is generated.}"
: "${TABQP_KEYSTORE_PASSWORD:?Set TABQP_KEYSTORE_PASSWORD.}"
: "${TABQP_KEY_ALIAS:?Set TABQP_KEY_ALIAS.}"
: "${TABQP_KEY_PASSWORD:?Set TABQP_KEY_PASSWORD.}"

if [[ ! -s "$TABQP_KEYSTORE_PATH" ]]; then
    echo "The configured existing keystore does not exist or is empty: $TABQP_KEYSTORE_PATH" >&2
    exit 2
fi

command -v keytool >/dev/null
command -v sha256sum >/dev/null

export TABQP_KEYSTORE_PATH
chmod +x ./gradlew
./gradlew --no-daemon --stacktrace clean testReleaseUnitTest assembleRelease

APK="app/build/outputs/apk/release/app-release.apk"
test -s "$APK"

APKSIGNER_OUTPUT="$("$APKSIGNER" verify --verbose --print-certs "$APK")"
printf '%s\n' "$APKSIGNER_OUTPUT"

EXPECTED_CERT_SHA="$(
    keytool -exportcert -storetype PKCS12 \
        -keystore "$TABQP_KEYSTORE_PATH" \
        -storepass "$TABQP_KEYSTORE_PASSWORD" \
        -alias "$TABQP_KEY_ALIAS" \
        | sha256sum | awk '{print tolower($1)}'
)"
ACTUAL_CERT_SHA="$(
    printf '%s\n' "$APKSIGNER_OUTPUT" \
        | sed -n 's/^Signer #1 certificate SHA-256 digest: //p' \
        | head -n 1 | tr -d ':[:space:]' | tr '[:upper:]' '[:lower:]'
)"

if [[ -z "$ACTUAL_CERT_SHA" || "$ACTUAL_CERT_SHA" != "$EXPECTED_CERT_SHA" ]]; then
    echo "APK signing certificate does not match the configured persistent keystore." >&2
    exit 1
fi

if [[ -n "${TABQP_EXPECTED_CERT_SHA256:-}" ]]; then
    PINNED_CERT_SHA="$(printf '%s' "$TABQP_EXPECTED_CERT_SHA256" | tr -d ':[:space:]' | tr '[:upper:]' '[:lower:]')"
    if [[ "$ACTUAL_CERT_SHA" != "$PINNED_CERT_SHA" ]]; then
        echo "APK signer differs from TABQP_EXPECTED_CERT_SHA256." >&2
        exit 1
    fi
fi

sha256sum "$APK"
echo "Signed with the existing persistent keystore; no key was generated."
