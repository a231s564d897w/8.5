# Building

## Requirements

- JDK 17
- Android SDK platform 36
- Android Build Tools 36.0.0
- Network access for Gradle and Android SDK dependencies

## Commands

Run the host-side QS contract lab:

    tools/qs-lab/run-tests.sh

Run Android unit tests and build a debug APK:

    ./gradlew --no-daemon clean testDebugUnitTest assembleDebug

GitHub Actions runs the host-side lab first and proceeds to the Android build only when those tests pass.

## Signing

Release signing is optional for local development. The Gradle configuration accepts a local keystore.properties file or the TABQP_KEYSTORE_* environment variables. Do not commit private signing credentials.
