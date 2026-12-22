"""Static check of the actual rendered JWST badge label; not a device test."""
import re
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

MAIN = Path(__file__).resolve().parents[2] / "app/src/main"
KOTLIN = MAIN / "java/com/synthesis"
EXPECTED = {
    "BREAKTHROUGH_CANDIDATE": ("jwst_residual_large", "5.0"),
    "HIGH_SIGNIFICANCE": ("jwst_residual_above_comparison_threshold", "3.5"),
    "MODERATE_DEVIATION": ("jwst_residual_moderate", "2.5"),
    "MARGINAL_OUTLIER": ("jwst_residual_marginal", "0.0"),
}


class SpectralResidualBadgeTest(unittest.TestCase):
    def test_ui_routes_all_severities_to_localized_comparison_labels(self):
        view = (KOTLIN / "ui/screens/JwstTransmissionSpectroscopyView.kt").read_text()
        badge = re.search(
            r"stringResource\(when\s*\(anomaly\.noveltyLevel\)\s*\{([^}]+)\}\)",
            view, re.S,
        )
        self.assertIsNotNone(badge)
        self.assertEqual(
            dict(re.findall(r"AnomalyNoveltyLevel\.([A-Z_]+)\s*->\s*R\.string\.(\w+)", badge[1])),
            {k: v[0] for k, v in EXPECTED.items()},
        )
        for locale in ("values", "values-ro", "values-it", "values-de"):
            root = ET.parse(MAIN / "res" / locale / "strings.xml").getroot()
            for name, _ in EXPECTED.values():
                labels = root.findall(f"./string[@name='{name}']")
                self.assertEqual(len(labels), 1, (locale, name))
                self.assertRegex(labels[0].text or "", r"(?i)deviation|abatere|scostamento|abweichung")
                self.assertNotRegex(labels[0].text or "", r"(?i)descoper|discov|scopert|entdeck|σ|S/N")

    def test_existing_threshold_constants_have_not_changed(self):
        models = (KOTLIN / "domain/model/exoplanet/PlanetarySpectralAnomalyModels.kt").read_text()
        enum = models.split("enum class AnomalyNoveltyLevel")[1].split("}", 1)[0]
        self.assertEqual(
            dict(re.findall(r'([A-Z_]+)\((?:"[^"]+", )?([\d.]+)\)', enum)),
            {k: v[1] for k, v in EXPECTED.items()},
        )
