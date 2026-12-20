# SINTESYS: Romanian, Italian, English and German runtime copy

Baseline: `integration-rc123` at `ccede46`. This change is presentation-only.
Target eligibility, download scheduling, scientific models, numeric thresholds,
evidence and record formats are not reinterpreted as localized prose.

| Surface | Corrected and covered |
|---|---|
| Autonomous Planet Hunter | New runs persist typed events plus numeric arguments. The reader also translates recognized statuses already stored in the old Romanian format, without rerunning the survey. Sector pairs, TIC and HTTP numbers remain arguments. Review and retry outcomes have all four localized variants. |
| Android notification channels and payloads | Hunter, TESS MAST polling, TOI catalog selection, GPS transit prediction, Celestron and telescope mount services use the persisted app locale when reading resources, even from a service context. Catalog selection and predictions are still distinguished from a new detection. Existing channel IDs and user notification settings are not replaced. |
| TESS and MAST telemetry | Scheduled intervals, completed batches, partial acknowledgements and network errors render their app-owned wording in the active locale. Source diagnostics and catalog codes remain literal. |
| Shared scientific exports | UI saving/success/error messages follow the selected language. Existing files and machine-readable schema are not translated. |
| Other reviewed modules | See [module coverage and limits](MODULE_LOCALIZATION_AUDIT.md). Includes corrections to Advanced lab scope text, Exoplanet Archive, Terra/NASA/ESA/GWOSC and XILON/Deep Hunt strings. |

Run the source checks from the repository root:

```sh
python3 repair_audit/ui_visual/check-localization.py
python3 repair_audit/ui_visual/check-localization-boundaries.py --out app/build/reports/localization/source-inventory.json
```

The generated inventory indexes all production Kotlin source files, candidate text
sinks and explicit persisted status writes. It checks resource key parity, Android
format argument positions/types/precision syntax and duplicate resource names.
A candidate is not an untranslated string: it may be a resource lookup, model
value, provider name, unit, formula, navigation key or a code used for exports.
The scan is not an executable guarantee for every data-dependent path.

Regressions cover a saved Romanian Hunter state read through the four language
choices, an Italian runtime state update with a real TIC identifier (test fixture,
not a new observation), state codec/legacy handling, four-locale notification
resource lookup and dynamic nested work-status rendering. The source checks do not
substitute for the Android Gradle or emulator workflows. Provider-supplied values,
catalog identifiers, bounded technical diagnostics, and numerical evidence are
not translated by rewriting them.
