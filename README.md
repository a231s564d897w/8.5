# Tab Quick Panel — One UI 8.5 portrait-grid adaptation

This fork adapts [Tab Quick Panel](https://github.com/hyeok-yoo/oneui-tab-quickpanel) v0.2.1 for the supplied Samsung One UI 8.5 / Android 16 SystemUI build.

## Portrait Quick Settings

- Defaults to **4 columns**, preserving the stock portrait layout.
- Settings allow **4, 5, 6, 7, or 8 columns**; changes require a System UI restart.
- The selected width is propagated to the Compose grid renderer, edit-focus grid, Samsung `GridStoreImpl` bounds state, and the native reorder path. The change is not a renderer-only visual override.
- Stored portrait item coordinates are normalized when the selected width differs from the sidecar-recorded layout width. The source-width marker advances only after Samsung's live state matches the normalized list.
- Tile resize constraints and span validation are widened to the selected width while preserving vertical size and limiting a tile to the remaining space on its row.
- Multi-SIM resize affordance and default span follow the selected portrait width. Multi-SIM visibility/order remain Samsung-controlled.
- Samsung's native drag, add, resize, and rollback pipeline remains responsible for editing. This fork does not install a second rollback implementation.

## Landscape Quick Settings

The upstream v0.2.1 landscape tile-box editor fix is retained. Landscape continues to use its independent 8-column layout and its own edit/storage path; the portrait selector does not change landscape width.

For the supplied One UI 8.5 build, the arranger avoids writing the upstream cache fields `lastArrangeSourcePortrait` and `lastArrangeResult`, which are absent from that build's DEX. It continues to update the target build's arrangement StateFlows.

## Compatibility scope

- Adapted against the **single supplied One UI 8.5 / Android 16 SystemUI APK**.
- Xposed scope: `com.android.systemui`.
- Compatibility is checked from required SystemUI classes and method/field contracts. There is no model-name whitelist.
- This does **not** guarantee compatibility with every One UI 8.5 device, ROM port, or later SystemUI revision.

The upstream project's original dual-shade, notification, blur, scaling, and landscape features remain in the fork; this adaptation adds portrait-grid behavior rather than replacing those features.

## Build

Requires JDK 17 and Android SDK 36:

```sh
./gradlew assembleDebug
```

A release signing key may be supplied through `keystore.properties` or the `TABQP_KEYSTORE_*` environment variables. No signing key is included.

Application ID remains `io.github.hyeokyoo.tabqp`. This source revision uses versionCode `15` and versionName `0.3.11-8.5`.

## Validation status

The supplied SystemUI APK was statically inspected for the Compose grid argument positions, ViewModel delegate fields, GridStore state, static reorder method signature, containment helper, resize validators, and Multi-SIM span accessors. The supplied Vector export records the previous renderer/focus-width behavior and Samsung's reorder/rollback path.

The source has **not** been successfully built, installed, or runtime-tested on the device in this environment. Portrait reorder, add/remove, resize persistence, orientation independence, and rollback behavior must still be tested on the target system. Do not treat this source as a tested fix or an installable APK.

## Recovery

Before device testing, keep a working way to disable the module from Vector / LSPosed or KernelSU. If System UI becomes unstable, disable the module and restart System UI or reboot. Missing or invalid portrait-width preferences fall back to four columns.

## License

See [LICENSE](LICENSE). The upstream project is GPL-3.0; this derivative retains the upstream license and attribution.
