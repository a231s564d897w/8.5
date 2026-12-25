from __future__ import annotations

import re
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

LAB_ROOT = Path(__file__).resolve().parents[1]
REPO_ROOT = LAB_ROOT.parents[1]
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"


class ManifestPrivacyAndScopeTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.manifest_path = REPO_ROOT / "app/src/main/AndroidManifest.xml"
        cls.manifest = ET.parse(cls.manifest_path).getroot()
        cls.strings = ET.parse(REPO_ROOT / "app/src/main/res/values/strings.xml").getroot()

    def test_manifest_declares_no_android_permissions(self):
        permission_nodes = [
            node for node in self.manifest
            if node.tag in {"uses-permission", "uses-permission-sdk-23", "uses-permission-sdk-m"}
        ]
        self.assertEqual([], permission_nodes)
        self.assertNotIn("INTERNET", self.manifest_path.read_text())

    def test_xposed_shared_preferences_are_explicitly_enabled(self):
        metadata = {
            node.attrib.get(ANDROID_NS + "name"): node.attrib.get(ANDROID_NS + "value")
            for node in self.manifest.findall("./application/meta-data")
        }
        self.assertEqual("true", metadata.get("xposedsharedprefs"))

    def test_xposed_scope_is_only_main_systemui(self):
        array = self.strings.find("./string-array[@name='xposed_scope']")
        self.assertIsNotNone(array)
        self.assertEqual(["com.android.systemui"], [item.text for item in array.findall("item")])

    def test_preferences_expose_only_one_user_setting_key(self):
        source = (REPO_ROOT / "app/src/main/java/io/github/hyeokyoo/tabqp/Prefs.java").read_text()
        keys = re.findall(r"static final String (KEY_[A-Z0-9_]+)\s*=", source)
        self.assertEqual(["KEY_PORTRAIT_COLUMNS"], keys)

    def test_root_invocation_is_not_in_systemui_hook_or_preference_classes(self):
        base = REPO_ROOT / "app/src/main/java/io/github/hyeokyoo/tabqp"
        for name in ("MainHook.java", "Prefs.java", "GridColumns.java", "Stock.java", "Util.java"):
            with self.subTest(file=name):
                self.assertNotIn('"su"', (base / name).read_text())


if __name__ == "__main__":
    unittest.main(verbosity=2)
