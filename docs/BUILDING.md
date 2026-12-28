# Building

## Requirements
- JDK 17
- Android SDK platform 36 / Build Tools 36.0.0
- Network access for Gradle/SDK dependencies

## Local
```bash
tools/qs-lab/run-tests.sh
./gradlew --no-daemon --stacktrace clean testReleaseUnitTest assembleRelease
```

## Signing
CI/local release builds use the checked-in AOSP development test key in `ci/signing/` (pinned blob IDs / cert SHA-256 in workflow). Do not commit private signing credentials.
