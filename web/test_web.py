from html.parser import HTMLParser
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parent


class PageInventory(HTMLParser):
    def __init__(self):
        super().__init__()
        self.ids = []
        self.pages = []
        self.targets = []
        self.stylesheets = []
        self.scripts = []
        self.forms = 0
        self.password_inputs = 0
        self.external_assets = []

    def handle_starttag(self, tag, attrs):
        values = dict(attrs)
        if "id" in values:
            self.ids.append(values["id"])
        if "data-page" in values:
            self.pages.append(values["data-page"])
        if "data-page-target" in values:
            self.targets.append(values["data-page-target"])
        if tag == "form":
            self.forms += 1
        if tag == "input" and values.get("type", "").lower() == "password":
            self.password_inputs += 1
        if tag == "link" and values.get("rel") == "stylesheet":
            self.stylesheets.append(values.get("href", ""))
        if tag == "script" and values.get("src"):
            self.scripts.append(values["src"])
        for attr in ("src", "href"):
            value = values.get(attr, "")
            if value.startswith(("https://", "http://", "//")):
                self.external_assets.append(value)


class WebPrototypeTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.html = (ROOT / "index.html").read_text(encoding="utf-8")
        cls.css = (ROOT / "styles.css").read_text(encoding="utf-8")
        cls.js = (ROOT / "app.js").read_text(encoding="utf-8")
        cls.assistant_js = (ROOT / "assistant.js").read_text(encoding="utf-8")
        cls.assistant_css = (ROOT / "assistant.css").read_text(encoding="utf-8")
        cls.inventory = PageInventory()
        cls.inventory.feed(cls.html)

    def test_arabic_rtl_shell_has_six_sections(self):
        self.assertRegex(self.html, r'<html[^>]+lang="ar"[^>]+dir="rtl"')
        self.assertEqual(
            set(self.inventory.pages),
            {"home", "shift", "trips", "expenses", "reports", "settings"},
        )

    def test_every_navigation_target_exists(self):
        page_ids = set(self.inventory.pages)
        self.assertTrue(self.inventory.targets)
        self.assertTrue(set(self.inventory.targets).issubset(page_ids))

    def test_dom_ids_are_unique(self):
        self.assertEqual(len(self.inventory.ids), len(set(self.inventory.ids)))

    def test_only_local_assets_are_referenced(self):
        self.assertEqual(self.inventory.external_assets, [])
        self.assertEqual(self.inventory.stylesheets, ["./styles.css", "./assistant.css"])
        self.assertEqual(self.inventory.scripts, ["./assistant.js", "./app.js"])
        self.assertTrue((ROOT / "styles.css").is_file())
        self.assertTrue((ROOT / "assistant.css").is_file())
        self.assertTrue((ROOT / "assistant.js").is_file())
        self.assertIn('page.dataset.page="commander"', self.assistant_js)
        self.assertIn('nb.dataset.pageTarget="commander"', self.assistant_js)

    def test_prototype_does_not_collect_credentials_or_submit_forms(self):
        self.assertEqual(self.inventory.forms, 0)
        self.assertEqual(self.inventory.password_inputs, 0)
        self.assertIn('type="password"', self.assistant_js)
        self.assertIn('id="remember-key"', self.assistant_js)

    def test_no_storage_network_or_location_apis(self):
        forbidden = (
            r"\blocalStorage\b",
            r"\bsessionStorage\b",
            r"\bindexedDB\b",
            r"\bnavigator\.geolocation\b",
            r"\bnavigator\.serviceWorker\b",
            r"\bfetch\s*\(",
            r"\bXMLHttpRequest\b",
            r"\bWebSocket\b",
        )
        for pattern in forbidden:
            self.assertIsNone(re.search(pattern, self.js), pattern)
        self.assertIn("navigator.onLine", self.js)
        self.assertIn("localStorage", self.assistant_js)
        self.assertIn("api.groq.com/openai/v1/models", self.assistant_js)
        self.assertIn("speechSynthesis", self.assistant_js)
        self.assertIn("localStorage", self.assistant_js)
        self.assertIn("localStorage ليس", self.assistant_js)
        self.assertIn("localStorage ليس خزنة أسرار", self.assistant_js)

    def test_neural_model_scan_cancels_inflight_requests_and_prevents_overlap(self):
        self.assertIn("async function testModel(m,k,signal)", self.assistant_js)
        self.assertIn("signal},12000)", self.assistant_js)
        self.assertIn("const controller=new AbortController()", self.assistant_js)
        self.assertIn("if(controller.signal.aborted)break;", self.assistant_js)
        self.assertIn("if(scanCtl===controller)", self.assistant_js)
        self.assertIn("activeScan?.abort()", self.assistant_js)

    def test_responsive_and_reduced_motion_styles_exist(self):
        self.assertIn("@media (max-width: 760px)", self.css)
        self.assertIn("@media (max-width: 440px)", self.css)
        self.assertIn("@media (prefers-reduced-motion: reduce)", self.css)


if __name__ == "__main__":
    unittest.main()
