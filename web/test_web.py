from html.parser import HTMLParser
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parent


class PageInventory(HTMLParser):
    def __init__(self):
        super().__init__()
        self.ids = []
        self.sections = []
        self.stylesheets = []
        self.scripts = []
        self.forms = []
        self.password_inputs = []
        self.external_assets = []

    def handle_starttag(self, tag, attrs):
        values = dict(attrs)
        if "id" in values:
            self.ids.append(values["id"])
        if tag == "section":
            self.sections.append(values.get("aria-labelledby", ""))
        if tag == "form":
            self.forms.append(values.get("id", ""))
        if tag == "input" and values.get("type", "").lower() == "password":
            self.password_inputs.append(values.get("id", ""))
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
        cls.ai = (ROOT / "ai.js").read_text(encoding="utf-8")
        cls.inventory = PageInventory()
        cls.inventory.feed(cls.html)

    def test_arabic_rtl_delta_shell_contains_driver_sections(self):
        self.assertRegex(self.html, r'<html[^>]+lang="ar"[^>]+dir="rtl"')
        for heading in ("offer-title", "decision-title", "shift-title", "assistant-title"):
            self.assertIn(heading, self.inventory.sections)
        self.assertIn('id="model-panel"', self.html) if 'id="model-panel"' in self.html else self.assertIn("النماذج الذكية المجانية", self.html)

    def test_driver_controls_exist_and_have_unique_ids(self):
        required = {
            "start-shift", "end-shift", "open-accessibility", "approve-app",
            "toggle-reader", "fare", "pickup-km", "trip-km", "pickup-min",
            "trip-min", "evaluate-offer", "confirm-offer", "deep-analysis",
            "log-accepted", "log-skipped", "read-shift", "chat-form",
            "voice-input", "openrouter-key", "save-model-key",
            "test-model", "benchmark-models", "delete-model-key",
        }
        self.assertTrue(required.issubset(set(self.inventory.ids)))
        self.assertEqual(len(self.inventory.ids), len(set(self.inventory.ids)))

    def test_only_local_application_assets_except_documented_provider_link(self):
        self.assertEqual(self.inventory.external_assets, ["https://openrouter.ai/keys"])
        self.assertEqual(self.inventory.stylesheets, ["./styles.css"])
        self.assertEqual(self.inventory.scripts, ["./app.js"])
        self.assertTrue((ROOT / "styles.css").is_file())
        self.assertTrue((ROOT / "app.js").is_file())
        self.assertTrue((ROOT / "engine.js").is_file())
        self.assertTrue((ROOT / "ai.js").is_file())

    def test_forms_and_provider_secret_input_are_intentional_and_limited(self):
        self.assertEqual(set(self.inventory.forms), {"chat-form", "expense-form"})
        self.assertEqual(self.inventory.password_inputs, ["openrouter-key"])
        self.assertIn('autocomplete="off"', self.html)
        self.assertIn("احفظ بالمخزن الآمن", self.html)

    def test_storage_and_network_are_restricted_to_shift_settings_and_provider(self):
        forbidden = (
            r"\bsessionStorage\b",
            r"\bindexedDB\b",
            r"\bnavigator\.geolocation\b",
            r"\bnavigator\.serviceWorker\b",
            r"\bXMLHttpRequest\b",
            r"\bWebSocket\b",
        )
        combined = self.js + "\n" + self.ai
        for pattern in forbidden:
            self.assertIsNone(re.search(pattern, combined), pattern)
        self.assertIn("navigator.onLine", self.js)
        self.assertIn("currentOfferLogged", self.js)
        self.assertIn("invalidateCurrentEvaluation", self.js)
        self.assertIn("currentOfferSkipped", self.js)
        self.assertIn('const API = "https://openrouter.ai/api/v1"', self.ai)
        self.assertIn("saveJson(SHIFT_KEY", self.js)
        self.assertIn("saveJson(SETTINGS_KEY", self.js)
        self.assertNotRegex(self.ai, r'localStorage\.setItem\(["\'](?:openrouter|api[_-]?key|secret|token)')
        self.assertNotIn("rawScreenText", self.ai)
        self.assertNotIn("accessibilitySnapshot", self.ai)

    def test_responsive_and_reduced_motion_styles_exist(self):
        self.assertIn("@media (max-width:720px)", self.css)
        self.assertIn("@media (max-width:390px)", self.css)
        self.assertIn("@media (prefers-reduced-motion:reduce)", self.css)


if __name__ == "__main__":
    unittest.main()
