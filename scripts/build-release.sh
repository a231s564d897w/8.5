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
command -v curl >/dev/null
command -v base64 >/dev/null
command -v git >/dev/null
command -v sha256sum >/dev/null

AOSP_SECURITY_BASE="https://android.googlesource.com/platform/build/+/refs/heads/main/target/product/security"
EXPECTED_KEY_BLOB="586c1bd5cf96f9358f36b37ea98fef93f4d0a8e3"
EXPECTED_CERT_BLOB="e242d83e2bf72169ab0abd5280d4d455caef71eb"
EXPECTED_CERT_SHA="a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc"

chmod +x ./gradlew
./gradlew --no-daemon --stacktrace clean testReleaseUnitTest assembleRelease

APK_UNSIGNED="app/build/outputs/apk/release/app-release-unsigned.apk"
APK_SIGNED="app/build/outputs/apk/release/app-release.apk"
test -s "$APK_UNSIGNED"

KEY_DIR="$(mktemp -d)"
trap 'rm -rf "$KEY_DIR"' EXIT

curl --fail --silent --show-error --location --retry 3 \
    "$AOSP_SECURITY_BASE/testkey.pk8?format=TEXT" \
    | base64 --decode > "$KEY_DIR/testkey.pk8"
curl --fail --silent --show-error --location --retry 3 \
    "$AOSP_SECURITY_BASE/testkey.x509.pem?format=TEXT" \
    | base64 --decode > "$KEY_DIR/testkey.x509.pem"
chmod 600 "$KEY_DIR/testkey.pk8"
chmod 644 "$KEY_DIR/testkey.x509.pem"

ACTUAL_KEY_BLOB="$(git hash-object "$KEY_DIR/testkey.pk8")"
ACTUAL_CERT_BLOB="$(git hash-object "$KEY_DIR/testkey.x509.pem")"
if [[ "$ACTUAL_KEY_BLOB" != "$EXPECTED_KEY_BLOB" || "$ACTUAL_CERT_BLOB" != "$EXPECTED_CERT_BLOB" ]]; then
    echo "Fetched AOSP test-key files do not match the pinned official Git blob IDs." >&2
    exit 1
fi

"$APKSIGNER" sign \
    --key "$KEY_DIR/testkey.pk8" \
    --cert "$KEY_DIR/testkey.x509.pem" \
    --out "$APK_SIGNED" \
    "$APK_UNSIGNED"

VERIFY_OUTPUT="$("$APKSIGNER" verify --verbose --print-certs "$APK_SIGNED")"
printf '%s\n' "$VERIFY_OUTPUT"
ACTUAL_CERT_SHA="$(printf '%s\n' "$VERIFY_OUTPUT" \
    | sed -n 's/^Signer #1 certificate SHA-256 digest: //p' \
    | head -n 1 | tr -d ':[:space:]' | tr '[:upper:]' '[:lower:]')"
if [[ "$ACTUAL_CERT_SHA" != "$EXPECTED_CERT_SHA" ]]; then
    echo "Signed APK certificate does not match the pinned AOSP test key." >&2
    exit 1
fi

sha256sum "$APK_SIGNED" | tee "$APK_SIGNED.sha256"
echo "Signed with the same pinned AOSP development test key on every build; no key was generated."
