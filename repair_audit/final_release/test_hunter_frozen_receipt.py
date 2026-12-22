"""Static source/locale contracts for frozen Hunter scope and archive status."""
from pathlib import Path
from xml.etree import ElementTree as ET
import unittest

MAIN = Path(__file__).resolve().parents[2] / "app/src/main"

class HunterFrozenReceiptTest(unittest.TestCase):
    def test_for_all_locales_scope_matches_current_ordinary_index(self):
        runner = (MAIN/"java/com/synthesis/service/worker/HunterSurveyRunner.kt").read_text()
        planner = (MAIN/"java/com/synthesis/engine/xilon/HunterSectorPlanner.kt").read_text()
        self.assertIn("LAST_ORDINARY_SUPPLEMENTAL_SECTOR = 109", planner)
        self.assertIn("seed, indexedProducts + cadenceInventory?.standardSupplement.orEmpty()", runner)
        for loc in ("", "-ro", "-it", "-de"):
            node = ET.parse(MAIN/f"res/values{loc}/hunter_strings.xml").find(".//string[@name='hunter_adaptive_scope']")
            self.assertIsNotNone(node)
            self.assertIn("1–109", node.text)
            self.assertNotIn("1–100", node.text)

    def test_nasa_timing_status_is_not_an_exomast_header_assertion(self):
        runner = (MAIN/"java/com/synthesis/service/worker/HunterSurveyRunner.kt").read_text()
        exo,nas=runner.split('val record = JSONObject().put("source", "EXOMAST_TCE")',1)[1].split('JSONObject().put("source", "NASA_PSCOMPPARS")',1)
        nas=nas.split("timing = timing)",1)[0]
        self.assertIn("NOT_REPORTED_IN_EXOMAST_HEADER",exo)
        self.assertNotIn("NOT_REPORTED_IN_EXOMAST_HEADER",nas)
        self.assertIn("if (timing.errors != null)",nas)
        self.assertIn("REPORTED_IN_NASA_PSCOMPPARS",nas)
        self.assertIn("NOT_COMPARABLE_IN_NASA_PSCOMPPARS",nas)
