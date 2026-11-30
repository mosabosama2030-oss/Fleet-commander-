from html.parser import HTMLParser
from pathlib import Path
import re
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parent
HTML_PATH = ROOT / "index.html"
EXPECTED_PAGES = {
    "home", "command", "shift", "trips", "expenses",
    "history", "reports", "assistant", "settings",
}


class Inventory(HTMLParser):
    def __init__(self):
        super().__init__()
        self.ids = []
        self.pages = []
        self.targets = []
        self.sections = []
        self.styles = 0
        self.scripts = 0
        self.external_assets = []
        self.external_script_sources = []
        self.external_stylesheets = []
        self.forms = 0
        self.password_inputs = 0
        self.mobile_nav = False

    def handle_starttag(self, tag, attrs):
        values = dict(attrs)
        if "id" in values:
            self.ids.append(values["id"])
        if "data-page" in values:
            page = values["data-page"]
            self.pages.append(page)
            self.sections.append((page, values.get("aria-labelledby")))
        if "data-page-target" in values:
            self.targets.append(values["data-page-target"])
        if "mobile-nav" in values.get("class", "").split():
            self.mobile_nav = True
        if tag == "style":
            self.styles += 1
        if tag == "script":
            self.scripts += 1
            if values.get("src"):
                self.external_script_sources.append(values["src"])
        if tag == "link" and values.get("rel", "").lower() == "stylesheet":
            self.external_stylesheets.append(values.get("href", ""))
        if tag == "form":
            self.forms += 1
        if tag == "input" and values.get("type", "").lower() == "password":
            self.password_inputs += 1
        for attr in ("src", "href"):
            value = values.get(attr, "")
            if value.startswith(("https://", "http://", "//")):
                self.external_assets.append(value)


class SingleFileWebTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.html = HTML_PATH.read_text(encoding="utf-8")
        cls.inventory = Inventory()
        cls.inventory.feed(cls.html)
        scripts = re.findall(
            r"<script\b[^>]*>([\s\S]*?)</script\s*>", cls.html, flags=re.IGNORECASE
        )
        styles = re.findall(
            r"<style\b[^>]*>([\s\S]*?)</style\s*>", cls.html, flags=re.IGNORECASE
        )
        cls.javascript = scripts[0] if len(scripts) == 1 else ""
        cls.css = styles[0] if len(styles) == 1 else ""

    def test_single_document_contains_rtl_html_css_and_javascript(self):
        self.assertRegex(self.html, r'<html[^>]+lang="ar"[^>]+dir="rtl"')
        self.assertEqual(self.inventory.styles, 1)
        self.assertEqual(self.inventory.scripts, 1)
        self.assertTrue(self.css.strip())
        self.assertTrue(self.javascript.strip())
        self.assertEqual(self.inventory.external_stylesheets, [])
        self.assertEqual(self.inventory.external_script_sources, [])
        self.assertEqual(self.inventory.external_assets, [])

    def test_nine_sections_are_unique_and_have_valid_headings(self):
        self.assertEqual(len(self.inventory.pages), 9)
        self.assertEqual(set(self.inventory.pages), EXPECTED_PAGES)
        self.assertEqual(len(self.inventory.pages), len(set(self.inventory.pages)))
        ids = set(self.inventory.ids)
        self.assertEqual(len(self.inventory.ids), len(ids))
        for page, heading_id in self.inventory.sections:
            self.assertIsNotNone(heading_id, page)
            self.assertIn(heading_id, ids, page)

    def test_all_navigation_targets_point_to_existing_sections(self):
        self.assertGreaterEqual(len(self.inventory.targets), 9)
        self.assertTrue(set(self.inventory.targets).issubset(EXPECTED_PAGES))
        self.assertTrue(self.inventory.mobile_nav)

    def test_javascript_has_valid_syntax(self):
        with tempfile.NamedTemporaryFile(
            mode="w", suffix=".js", encoding="utf-8", delete=False
        ) as temporary:
            temporary.write(self.javascript)
            temporary_path = temporary.name
        try:
            result = subprocess.run(
                ["node", "--check", temporary_path],
                text=True,
                capture_output=True,
                check=False,
            )
            self.assertEqual(result.returncode, 0, result.stderr or result.stdout)
        finally:
            Path(temporary_path).unlink(missing_ok=True)

    def test_no_external_data_collection_or_browser_persistence(self):
        forbidden = (
            r"\blocalStorage\b", r"\bsessionStorage\b", r"\bindexedDB\b",
            r"\bnavigator\.geolocation\b", r"\bnavigator\.serviceWorker\b",
            r"\bfetch\s*\(", r"\bXMLHttpRequest\b", r"\bWebSocket\b",
            r"\bSpeechRecognition\b", r"\bSpeechSynthesis\b",
        )
        for pattern in forbidden:
            self.assertIsNone(re.search(pattern, self.javascript), pattern)
        self.assertEqual(self.inventory.forms, 0)
        self.assertEqual(self.inventory.password_inputs, 0)

    def test_responsive_and_accessibility_preferences_are_present(self):
        for breakpoint in ("1150px", "820px", "620px", "390px"):
            self.assertIn(breakpoint, self.css)
        self.assertIn("prefers-reduced-motion", self.css)
        self.assertIn(":focus-visible", self.css)
        self.assertIn("aria-expanded", self.html)
        self.assertIn("aria-current", self.html)

    def test_unavailable_runtime_features_are_not_misrepresented(self):
        self.assertIn("لا توجد إشارات حية", self.html)
        self.assertIn("لا توجد أحداث مسجلة", self.html)
        self.assertIn("المحرك المالي غير مفعّل", self.html)
        self.assertIn("المساعد غير مفعّل", self.html)
        self.assertIn("لا GPS", self.html)
        self.assertIn("disabled", self.html)


if __name__ == "__main__":
    unittest.main()
