# Privacy Policy

Quick Settings Grid is an offline LSPosed / Vector module for portrait Quick Settings behavior.

## Data and network

- The Android manifest declares no permissions, including INTERNET or ACCESS_NETWORK_STATE.
- The project does not include analytics, telemetry, advertisements, tracking, or remote crash reporting.
- Notification text and other notification content are not read, logged, stored, or transmitted.
- The only intended user preference is the selected portrait column count (4–8), stored locally.
- No network connection is required for module operation.

## Xposed scope

Hooks are intended to run only in the main com.android.systemui process. Shared settings are read by System UI through LSPosed / Vector's xposedsharedprefs mechanism.

Samsung remains responsible for native tile editing, add/remove operations, ordering, persistence, and rejected-drop rollback. The module must not create a competing tile database or collect notification content.

## Root usage

The System UI hooks do not request root. The settings application requests su only after the user explicitly selects Restart System UI and confirms the action. That command is used only to restart com.android.systemui.

## Diagnostics

Diagnostics are limited to technical hook and layout state. Personal identifiers, network names, notification content, and unrelated device information must not be logged or included in public issue reports. Redact personal information before sharing diagnostic output.
