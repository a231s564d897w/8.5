# Privacy Policy

**Project:** One UI 8.5 Quick Settings Grid  
**Package:** `io.github.hyeokyoo.tabqp`

One UI 8.5 Quick Settings Grid is an offline LSPosed / Vector module. It does not collect, store, transmit, or share personal data.

## Data and network

- The Android manifest declares no permissions, including `INTERNET` or `ACCESS_NETWORK_STATE`.
- The app contains no analytics, telemetry, advertisements, tracking, or remote crash-reporting SDKs.
- Notification text and other notification content are not read, logged, saved, or transmitted by the module.
- The only persistent app setting is the selected portrait Quick Settings column count, stored locally using Android SharedPreferences.

## Xposed scope

Hooks are installed only in the main `com.android.systemui` process. They adjust the portrait Quick Settings grid and portrait tile resize constraints in memory. Samsung remains responsible for tile ordering, edit transactions, persistence, and rollback.

Preferences are shared read-only with SystemUI through LSPosed / Vector's `xposedsharedprefs` mechanism.

## Root usage

The hooks do not request root. The app invokes `su` only after the user explicitly presses **Restart System UI** and confirms the dialog. That command is used only to restart `com.android.systemui`.

## Contact

Use the repository's GitHub issue tracker for privacy or security questions. Redact personal information from attached logs.
