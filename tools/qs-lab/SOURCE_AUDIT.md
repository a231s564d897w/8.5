# Upstream Source Audit — Focused Quick Settings Rework

**Audit baseline:** upstream `main`, commit `9c83b6de5915dcdeb66926e93a4a56e4b05b62d0`  
**Working branch:** `rework`  
**Purpose:** identify what the portrait Quick Settings module needs, without importing the previous 8.5 implementation wholesale.

## Keep

- Android Gradle wrapper, root build configuration, app module, Xposed API dependency, manifest entry-point metadata, and GPL license.
- Minimal launcher/application shell needed for LSPosed / Vector to expose module settings.
- No-permission manifest posture and the `xposedsharedprefs` bridge.
- A small crash-loop guard if its behavior remains isolated and safe; review before deciding its final form.

## Rewrite

| Existing source | Required treatment |
|---|---|
| `MainHook.java` | Replace tablet feature installation with a narrowly scoped main-`com.android.systemui` loader and the portrait QS hooks. |
| `Prefs.java` | Keep only the selected portrait column value (4–8), safe defaults, and read-only SystemUI preference access. |
| `SettingsActivity.java` | Replace the preview/dashboard with a minimal column selector and explicit SystemUI restart action. |
| `Stock.java` | Retain only verified One UI 8.5 QS class names used by the focused hooks. |
| `Util.java` | Retain only required logging/orientation/reflection support. |
| `PRIVACY.md`, `README.md`, build/test docs | Rewrite for the single QS purpose; no device model or personal diagnostics in public documentation. |

## Remove Candidates — Confirmed Tablet-Only Dependency Cluster

The clean upstream entry point installs these features, and their references resolve within the tablet-specific code cluster:

- `DualShade.java`, `DualShadePreviewView.java`
- `NotiCard.java`, `PanelBlur.java`, `TwoColumn.java`
- `Picker.java`, `UiScale.java`
- `DefaultLandscape.java`, `GridHeightFix.java`, `GridStore.java`
- `LandscapeArranger.java`, `LandscapeGrid.java`, `LandscapeLayout.java`
- `Deopt.java`, `Diag.java`, `FieldRef.java`, `ResRef.java` where no remaining focused hook requires them
- Tablet screenshot assets, `README.ko.md`, Korean resource strings, and funding metadata.

The screenshot assets in the upstream tree total **11,912,225 bytes (11.36 MiB)** including the app icon. They are not needed for the focused module.

## Dependency Cautions

- The upstream Java helper `GridStore.java` is not Samsung's SystemUI `GridStoreImpl`. Removing the upstream tablet helper must not remove or confuse the private SystemUI store contract.
- Keep Samsung's `PanelItemStoreImpl`, native editor, add/remove operations, DataStore persistence, and rollback as the behavior being integrated with—not replaced.
- The focused implementation must separately account for renderer width, edit-focus width, live GridStore bounds, reorder dimensions, resize affordances, span validation, selected items, available items, and dynamic-position state.
- `QuickTileBox` outer span and its internal tile grid are separate concerns. Multi-SIM's default span, resize affordance, span validation, and dynamic-position entry must not be treated as one field or one collection.
- `SafeMode`, `Prefs`, and generic reflection/logging helpers are not deletion candidates until their retained requirements are decided.

## Decision Rule

A file is removed only after its references, manifest/resource consumers, and build dependencies are checked. This audit is a classification map, not a deletion record. The next implementation step is to establish executable host-side tests before changing the production hook path.
