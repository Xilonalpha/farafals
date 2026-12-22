"""Static wording/branch regression, not a physical mount or visual test."""
from pathlib import Path
import unittest

root = Path(__file__).resolve().parents[2] / "app/src/main/java/com/synthesis"

class FrozenScienceLabelsTest(unittest.TestCase):
    def setUp(self):
        self.screen = (root / "ui/screens/AdvancedDiscoveryScreen.kt").read_text()
        self.translations = (root / "ui/i18n/TranslationsObservatory.kt").read_text()

    def test_dilution_controls_do_not_claim_rescue_or_gaia_query(self):
        self.assertIn('Text("EVALUATE DILUTION")', self.screen)
        self.assertNotIn('Text("RESCUE PLANET")', self.screen)
        self.assertIn('ifBlank { "Manual dilution scenario" }', self.screen)
        self.assertIn('QuadText("EVALUATE DILUTION", "EVALUEAZĂ DILUȚIA", "VALUTA LA DILUIZIONE", "VERDÜNNUNG BEWERTEN")', self.translations)

    def test_physical_mount_command_is_not_displayed_as_measured_pointing(self):
        self.assertIn('if (telemetry.connectionMode != MountConnectionMode.SIMULATION_MODE) return@Canvas', self.screen)
        self.assertIn('if (isSimulation) telemetry.currentRaFormatted else "N/A"', self.screen)
        self.assertIn('if (isSimulation) telemetry.currentDecFormatted else "N/A"', self.screen)
        self.assertIn('isCurrentTarget && isSimulation && telemetry.isSlewing', self.screen)
        self.assertIn('else if (isCurrentTarget) "SELECTED TARGET"', self.screen)
        self.assertNotIn("AXA OPTICĂ ALINIATĂ PE:", self.screen)
        self.assertNotIn("Montură centrată pe țintă", self.screen)
        self.assertIn('QuadText("PHYSICAL POSITION UNCONFIRMED",', self.translations)
