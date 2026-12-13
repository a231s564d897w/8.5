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
command -v keytool >/dev/null
command -v openssl >/dev/null

TEMP_DIR="$(mktemp -d "${TMPDIR:-/tmp}/s10e-qs-grid-release.XXXXXX")"
cleanup() {
    rm -rf "$TEMP_DIR"
}
trap cleanup EXIT HUP INT TERM

KEYSTORE="$TEMP_DIR/release-temporary.p12"
KEY_ALIAS="s10e-qs-grid-temporary"
STORE_PASSWORD="$(openssl rand -hex 32)"
KEY_PASSWORD="$STORE_PASSWORD"

umask 077
keytool -genkeypair \
    -noprompt \
    -storetype PKCS12 \
    -keystore "$KEYSTORE" \
    -storepass "$STORE_PASSWORD" \
    -keypass "$KEY_PASSWORD" \
    -alias "$KEY_ALIAS" \
    -keyalg RSA \
    -keysize 3072 \
    -validity 7 \
    -dname "CN=S10e Quick Settings Grid Temporary Build, OU=Ephemeral, O=Local Test, C=PH"

export TABQP_KEYSTORE_PATH="$KEYSTORE"
export TABQP_KEYSTORE_PASSWORD="$STORE_PASSWORD"
export TABQP_KEY_ALIAS="$KEY_ALIAS"
export TABQP_KEY_PASSWORD="$KEY_PASSWORD"

chmod +x ./gradlew
./gradlew --no-daemon --stacktrace clean testReleaseUnitTest assembleRelease

APK="app/build/outputs/apk/release/app-release.apk"
test -s "$APK"
"$APKSIGNER" verify --verbose --print-certs "$APK"
sha256sum "$APK"

echo
echo "Release APK: $ROOT/$APK"
echo "Temporary signing key will now be deleted."
