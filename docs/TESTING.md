# Release APK and device test procedure

## What the GitHub Actions workflow checks

The **Android Release APK** workflow runs on pushes to **main** and can also be started manually from the Actions tab. It refuses to run from another branch.

It performs a release-only build:

- **testReleaseUnitTest**
- **assembleRelease**

It then inspects the produced APK for:

- Application ID **io.github.hyeokyoo.tabqp**.
- Release variant output with **debuggable=false**.
- Minimum SDK 34.
- Xposed module metadata and the **xposedsharedprefs** declaration.
- **assets/xposed_init** pointing to **io.github.hyeokyoo.tabqp.MainHook**.
- The **MainHook**, **PortraitGrid**, and **PortraitResizeLimits** classes in DEX.
- A valid APK signature whose certificate matches the temporary key created for that run.

The workflow uploads only the release APK and its SHA-256 checksum. The artifact is retained for 14 days.

## Signing model and install implications

Each workflow run creates a new random PKCS#12 signing key under the GitHub runner's temporary directory. The key is used only for that build step and is deleted when the step exits. It is not a repository file, GitHub secret, cache entry, or uploaded artifact.

**Every run has a different signing identity.** Android will not accept a new APK as an in-place update when its signing certificate differs from the installed package. To install an artifact from a later workflow run, uninstall the existing **io.github.hyeokyoo.tabqp** package first, then install the new APK. Uninstalling removes the module app's local data and preferences. Recheck the module's enabled state and **com.android.systemui** scope in LSPosed or Vector after reinstalling.

A debug APK and release APK use the same application ID, so they cannot normally be installed side-by-side. They can update one another only when signed with the same certificate. The CI release APK is deliberately not signed with a persistent certificate, so treat each build as a clean test install.

For repeated upgrades without uninstalling, a stable private signing key would be required. That is intentionally not used by this workflow because the requested policy is temporary signing material only.

## Physical-device validation

GitHub Actions can compile and inspect the package, but it cannot prove that the hooks work against the Samsung SystemUI build on the S10e. Complete these checks on the target phone after installing the release APK:

1. Confirm Vector/LSPosed has the module enabled and **com.android.systemui** in its scope. Open the module settings and verify that Xposed shared preferences are available.
2. Restart System UI using the normal module control/recovery procedure.
3. Confirm the fresh Vector/LSPosed log shows **MainHook** loaded into **com.android.systemui** and the expected portrait and landscape hooks installed.
4. Set portrait width to 4, then test 5, 6, 7, and 8 separately. Restart System UI where the setting indicates it is required.
5. In each width, test moving tiles across rows and into the far-right columns, adding and removing tiles, and exiting/re-entering edit mode.
6. Resize ordinary tiles, Media Player, and Multi-SIM where available. Confirm the final geometry is retained after leaving edit mode.
7. Close and reopen Quick Settings, restart System UI, and verify that tile positions and widths persist.
8. Rotate to landscape and confirm its separate 8-column layout remains independent. Return to portrait and verify the selected portrait width and arrangement remain intact.
9. Test a rejected drop and confirm Samsung's native rollback restores the original arrangement without leaving the grid in a damaged state.

Do not treat a hook-installation message alone as a functional pass. The actual edit, resize, save, reopen, and restart paths must work.

## Vector / LSPosed log checks

The previous supplied Vector export showed the module loading and several hooks installing, but also contained repeated messages of this form:

    TabQP: portrait reorder grid-size sync skipped: java.lang.NullPointerException

That export contained 96 occurrences. The current **main** source corrects the previously identified delegate-field mismatch and static-method receiver assumption, but the installed APK from that log session was not available for a byte-for-byte comparison. Therefore the old log does not establish whether the newest source fixes the runtime behavior.

After installing a fresh CI artifact, export a new Vector log and check:

- The module is loaded in **com.android.systemui**.
- There are no new portrait reorder grid-size synchronization **NullPointerException** messages.
- There are no **NoSuchMethodError**, **NoSuchFieldError**, **ClassNotFoundException**, **VerifyError**, or other **LinkageError** messages from TabQP hooks.
- There are no TabQP-caused **FATAL EXCEPTION** entries or repeated unexpected System UI restarts.
- Reorder, resize, and native rollback messages correspond to the action being tested.

A System UI process restart by itself is not proof of a crash; distinguish an intentional restart from a fatal exception and crash loop. Also distinguish unrelated Android/One UI service errors from exceptions whose stack trace points into TabQP or a hooked Samsung call path.

Upload the fresh Vector export together with the CI run's commit SHA and APK checksum when reviewing a failure. Redact personal identifiers before sharing logs.
