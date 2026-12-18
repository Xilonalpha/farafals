# SINTESYS integration release candidate | Evidence for independent review

This is a technical review dossier for a specialist. It does not imply independent evaluation, endorsement or scientific certification by NASA, ESA or STScI.

## Verified baseline

Baseline: [a22f27c](https://github.com/Xilonalpha/farafals/commit/a22f27cb57ad05f0ca876feb544d70d8445a8587). The [build/JVM/lint](https://github.com/Xilonalpha/farafals/actions/runs/50380368707), [API 29/35 device](https://github.com/Xilonalpha/farafals/actions/runs/50380368774) and [MAST WASP-126 / TOI-663](https://github.com/Xilonalpha/farafals/actions/runs/50380368569) workflows succeeded. The downloaded JVM XML contains 250 tests, zero failures, errors or skips; the device jobs ran five cases per API. The lint XML contains 14 dependency suggestions, not 14 code defects (see [disposition](DEPENDENCIES.md)). These are **baseline only**. A successful build is not a full interaction or scientific audit.

## Evidence and boundaries

| Area | Evidence to inspect | Remaining verification |
|---|---|---|
| FAP | [Protocol, split gate and real MAST replay](../residual_replay/fap_protocol.md). Six products, 82,478 accepted cadences, 19,592 grouped samples and 11 actual searches. Two of four unreviewed sources passed the primary BLS gate. No probability is inferred. | Separately labeled development and validation null TICs, coverage against a locked survey/trial family, justification of exchangeability, and enough independent targets to support uncertainty at the desired tail. |
| Dependencies | [Exact previous list, selected maintenance updates, held pins and sources](DEPENDENCIES.md). | Same-revision build/test, installed device and billing/persistence scenarios, resolved transitive advisory review and measured performance. |
| Android interactions | Existing instrumented tests plus three new real MainActivity tests for settings dialogs, form validation, and navigation to a rejected TIC and back. | New test case source is not proof of execution. A device run does not cover every control/network mode; the 29 screen and 21 component files are an inventory, not a coverage claim. |
| Scientific engines | [Production Kotlin MAST regression](../wasp126/REVIEW.md), the ephemeris time-standard/reference guards, JPL timing comparison and live ASAS-SN controls below. 233 production Kotlin and 40 engine files indexed. | No independent formula-by-formula audit across the full app. Model limitations, uncertainty propagation, multi-sector coverage, and end-to-end catalog UI failures must still be verified. |

### Timing

The [NASA Exoplanet Archive PSCompPars definitions](https://exoplanetarchive.ipac.caltech.edu/docs/API_PS_columns.html) distinguish midpoint time systems and bibliographic sources. A live broad prefilter matched 463 entries: 264 explicitly BJD-TDB; 180 of those also had a common period/epoch reference. These counts describe the observed query response, not the current app's limited result count. Filtering out inconsistent references avoids mixing published ephemeris solutions; it does not certify their covariance or future accuracy.

[Horizons](https://ssd-api.jpl.nasa.gov/doc/horizons.html) Earth-center/SSB geometric ICRF vectors compared with the app's heliocentric formula (independent Python port): three directions and three epochs, maximum sampled absolute difference 1.2248 seconds (WASP-18, JD 2459950.5). This refutes a blanket physical error bound of 0.01 seconds; it does not characterize all-sky accuracy. Neither the observer term nor time-scale conversion accuracy is certified by this test. Reproduce with `python3 repair_audit/final_release/horizons_clock_crosscheck.py`. See [Eastman et al.](https://doi.org/10.1086/655938).

### Catalog control

The [CDS ASAS-SN catalog table](https://cdsarc.cds.unistra.fr/viz-bin/ReadMe/II/366?format=html) returned one RRAB row for J102525.66+284707.1 at ICRS (156.3569166667°, 28.7853055556°), 60 arcsec, the object in [Jayasinghe et al. Fig. 2](https://doi.org/10.1093/mnras/stz844). The same endpoint/table/radius returned zero rows for TOI-700 at (97.0967865903°, −65.5793115482°). These direct HTTP checks are separate from CI running the Kotlin parser. Zero rows in a cone neither exclude astrophysical variability nor imply a new object.

## Reproduction on a pinned revision

Use JDK 21, the committed Gradle wrapper and Android SDK 36. Run:
```sh
python3 repair_audit/source_inventory.py > inventory.json
python3 -m unittest discover -s repair_audit/residual_replay -p 'test_*.py'
bash gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
# With an API 29 or API 35 emulator online:
bash gradlew :app:connectedDebugAndroidTest
```

Record the exact Git SHA alongside every test result. Check GitHub Actions for workflows attached to that commit; an absent workflow is not a pass. Use only a matching APK artifact as evidence. Generate a production AAB only with authorized release signing, a valid Play version code and passing release gates. This dossier does not include credentials or submit anything to an external reviewer.
