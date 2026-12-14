#!/usr/bin/env python3
"""Guard the project scope: only the S10e portrait Quick Settings grid remains."""

from pathlib import Path
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
JAVA_DIR = ROOT / "app/src/main/java/io/github/hyeokyoo/tabqp"
ALLOWED_JAVA = {
    "GridColumns.java",
    "GridPreviewView.java",
    "MainHook.java",
    "PortraitGrid.java",
    "PortraitResizeLimits.java",
    "Prefs.java",
    "SafeMode.java",
    "SettingsActivity.java",
    "Stock.java",
    "Util.java",
}

errors = []
actual_java = {path.name for path in JAVA_DIR.glob("*.java")}
unexpected = sorted(actual_java - ALLOWED_JAVA)
missing = sorted(ALLOWED_JAVA - actual_java)
if unexpected:
    errors.append("Unrelated Java source files remain: " + ", ".join(unexpected))
if missing:
    errors.append("Required S10e grid source files are missing: " + ", ".join(missing))

main_hook = (JAVA_DIR / "MainHook.java").read_text(encoding="utf-8")
for required in (
    "PortraitGrid.install(classLoader)",
    "PortraitResizeLimits.install(classLoader)",
    "lpparam.packageName",
    "lpparam.processName",
):
    if required not in main_hook:
        errors.append(f"MainHook is missing required S10e setup: {required}")

for forbidden in (
    "Picker.install",
    "DualShade.install",
    "PanelBlur.install",
    "NotiCard.install",
    "TwoColumn.install",
    "LandscapeGrid.install",
    "LandscapeArranger.install",
    "DefaultLandscape.install",
    "GridHeightFix.install",
    "UiScale.install",
):
    if forbidden in main_hook:
        errors.append(f"Unrelated hook still installed from MainHook: {forbidden}")

portrait_grid = (JAVA_DIR / "PortraitGrid.java").read_text(encoding="utf-8")
for required in (
    'LAYOUT_COLUMNS_FILE = "tabqp_portrait_layout_columns_v3"',
    "hookDurableLayoutPersistence(cl)",
    '"saveTiles"',
    "PreferenceDataSourceImpl$syncWithDataStore$3",
    "COROUTINE_SUSPENDED",
    "findMatchingPendingSave",
    "completePendingLayoutSave",
    "GridColumns.geometrySignature(geometry, columns)",
    "portrait durable layout save confirmed by DataStore",
    "portrait GridStore publisher input corrected",
    'MULTI_SIM_SPAN_FILE = "tabqp_multisim_span_width_v1"',
    "applySpecialPanelSpans",
    "isQuickTileBoxPanelItem",
    "writeMultiSimSpanWidth",
):
    if required not in portrait_grid:
        errors.append(f"Durable portrait persistence contract is missing: {required}")

resize_limits = (JAVA_DIR / "PortraitResizeLimits.java").read_text(encoding="utf-8")
for required in (
    'MEDIA_PLAYER, MULTI_SIM, ITEMS + "QuickTile"',
    'MEDIA_PLAYER, MULTI_SIM',
    '"isResizeEnabled"',
    "getSuperclass()",
    "MULTI_SIM_MIN_COLUMNS = 3",
    "Multi-SIM span validator accepts shrinking and expanding",
):
    if required not in resize_limits:
        errors.append(f"Multi-SIM resize contract is missing: {required}")

if "item.source.getClass().getName().equals" in portrait_grid:
    errors.append("Quick Tile Box width check must inspect the wrapped gridTileItem, not QSPanelItem.")

atomic_grid_install = (
    'install("PortraitGrid", () -> {\n'
    '            PortraitGrid.install(classLoader);\n'
    '            PortraitResizeLimits.install(classLoader);\n'
    '        });'
)
if atomic_grid_install not in main_hook:
    errors.append("Portrait grid and resize hooks must install as one guarded feature.")

geometry_tests = (ROOT / "app/src/test/java/io/github/hyeokyoo/tabqp/GridColumnsTest.java").read_text(
    encoding="utf-8"
)
for required in (
    "geometrySignatureDoesNotDependOnItemIterationOrder",
    "geometrySignatureRejectsOutOfBoundsOrInvalidSpans",
    "geometrySignatureChangesWhenCoordinatesOrSpansChange",
    "emptyLayoutHasAStableSignature",
):
    if required not in geometry_tests:
        errors.append(f"Portrait geometry regression test is missing: {required}")

manifest_path = ROOT / "app/src/main/AndroidManifest.xml"
manifest = ET.parse(manifest_path).getroot()
android_ns = "{http://schemas.android.com/apk/res/android}"
if any(item.attrib.get(android_ns + "name") == "android.permission.INTERNET"
       for item in manifest.findall("uses-permission")):
    errors.append("The module must not request android.permission.INTERNET.")
application = manifest.find("application")
if application is None:
    errors.append("AndroidManifest.xml has no application element.")
else:
    metadata = {
        item.attrib.get(android_ns + "name"): item
        for item in application.findall("meta-data")
    }
    for key in ("xposedmodule", "xposedminversion", "xposedsharedprefs", "xposedscope"):
        if key not in metadata:
            errors.append(f"Xposed metadata is missing: {key}")

strings_root = ET.parse(ROOT / "app/src/main/res/values/strings.xml").getroot()
scope_array = strings_root.find("string-array[@name='xposed_scope']")
scope_values = [] if scope_array is None else [item.text for item in scope_array.findall("item")]
if scope_values != ["com.android.systemui"]:
    errors.append("Xposed scope must contain only com.android.systemui.")

strings_files = [
    ROOT / "app/src/main/res/values/strings.xml",
    ROOT / "app/src/main/res/values-ko/strings.xml",
]
resource_keys = []
for path in strings_files:
    root = ET.parse(path).getroot()
    resource_keys.append({item.attrib.get("name") for item in root if item.tag == "string"})
if resource_keys[0] != resource_keys[1]:
    errors.append("English and Korean string resources do not have matching keys.")

gradle = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
for required in (
    'versionCode = 19',
    'versionName = "0.5.2-s10e"',
    'implementation("com.google.android.material:material:1.13.0")',
    'testImplementation("junit:junit:4.13.2")',
):
    if required not in gradle:
        errors.append(f"Gradle configuration missing: {required}")
if "android.useAndroidX=true" not in (ROOT / "gradle.properties").read_text(encoding="utf-8"):
    errors.append("AndroidX must be enabled for the Material settings UI.")
if not (ROOT / "app/src/main/res/layout/activity_settings.xml").is_file():
    errors.append("Material settings layout is missing.")
if "keystore.properties" in gradle or "Properties()" in gradle:
    errors.append("Persistent keystore.properties signing support must not be present.")

for relative in ("ci/signing/aosp-testkey.pk8", "ci/signing/aosp-testkey.x509.pem"):
    if not (ROOT / relative).is_file():
        errors.append(f"Pinned AOSP signing file is missing: {relative}")

workflow = (ROOT / ".github/workflows/android-release.yml").read_text(encoding="utf-8")
build_script = (ROOT / "scripts/build-release.sh").read_text(encoding="utf-8")
for required in (
    "AOSP_TESTKEY_PK8_BLOB",
    "AOSP_TESTKEY_CERT_BLOB",
    '"$APKSIGNER" sign',
    "app-release-unsigned.apk",
    "ci/signing/aosp-testkey.pk8",
    "ci/signing/aosp-testkey.x509.pem",
):
    if required not in workflow:
        errors.append(f"Fixed AOSP signing workflow is missing: {required}")
for required in (
    "EXPECTED_KEY_BLOB",
    "EXPECTED_CERT_BLOB",
    '"$APKSIGNER" sign',
    "git hash-object",
    'KEY_DIR="$ROOT/ci/signing"',
):
    if required not in build_script:
        errors.append(f"Local AOSP signing script is missing: {required}")
for path, signing_script in (
    (ROOT / ".github/workflows/android-release.yml", workflow),
    (ROOT / "scripts/build-release.sh", build_script),
):
    if "keytool -genkeypair" in signing_script or "openssl rand -hex" in signing_script:
        errors.append(f"Per-build signing key generation is forbidden in {path.relative_to(ROOT)}.")

if errors:
    print("S10e project-scope check failed:", file=sys.stderr)
    for error in errors:
        print(f" - {error}", file=sys.stderr)
    sys.exit(1)

print("S10e project-scope check passed.")
print("Only the portrait grid hooks and required module/settings infrastructure remain.")
