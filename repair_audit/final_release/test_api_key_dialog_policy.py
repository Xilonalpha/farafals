"""Static regression for the Compose API-key dialog wiring; not an IME/device test."""
import re
import unittest
from pathlib import Path


SOURCE = (
    Path(__file__).resolve().parents[2]
    / "app/src/main/java/com/synthesis/ui/components/ApiKeysSettingsDialog.kt"
)


class ApiKeyDialogPolicyTest(unittest.TestCase):
    def setUp(self):
        self.source = SOURCE.read_text(encoding="utf-8")

    def test_password_ime_options_are_independent_of_reveal(self):
        field = self.source.split("    OutlinedTextField(", 1)[1]
        self.assertRegex(
            field, r"keyboardOptions\s*=\s*KeyboardOptions\(\s*"
            r"keyboardType\s*=\s*KeyboardType\.Password\s*,\s*autoCorrect\s*=\s*false\s*\)",
        )
        self.assertIn(
            "if (visible) VisualTransformation.None else PasswordVisualTransformation()", field
        )

    def test_async_save_and_clear_gate_cancel_back_and_outside(self):
        self.assertRegex(
            self.source, r"onDismissRequest\s*=\s*\{\s*if\s*\(\s*!isSaving\s*\)\s*onDismiss\(\)\s*\}",
        )
        self.assertRegex(
            self.source, r"dismissButton\s*=\s*\{\s*TextButton\(\s*onClick\s*=\s*onDismiss,\s*enabled\s*=\s*!isSaving,",
        )
        for operation in ("onSaveKeys", "onClearAll"):
            self.assertRegex(
                self.source,
                rf"isSaving = true\s+saveError = null\s+{operation}(?:\([^\n]*?\))?\s*\{{ ok ->\s*isSaving = false",
            )
        for field in ("Groq", "Mistral", "Nasa"):
            self.assertRegex(self.source, rf"visible = show{field},\s*readOnly = isSaving,")
        self.assertRegex(self.source, r"OutlinedTextField\([\s\S]+?readOnly\s*=\s*readOnly,")
