# Release gate for com.syntesys

Keep this gate on integration-rc123. Nothing in this procedure publishes or submits the app.
Record the exact candidate commit and require the complete visual matrix, focused routes,
Android API 30–36 instrumentation, JVM regressions and package preflight on that commit.
Do not equate emulator evidence with physical Android or Play Billing acceptance.

## WASP-12 display regression

At f97db26 the Romanian 800x360 landscape configuration (API 35;
200% font) failed in the **after** run at the visible archive provenance assertion
(VisualAuditCaptureTest.kt:414). The dialog's generic acknowledgement could have
represented either a successful FITS import or an error. The stack alone does not
distinguish that from a viewport problem. The regression requires the dialog receipt,
the localized archive badge, the expected TIC, a minimum of 40 genuine measurements
and a displayed populated plot. On a short viewport it permits a real swipe between
the badge and the target, retaining screenshots of both. No criteria are skipped.
The focused job also exercises this exact configuration and is independent of the full
matrix so a full-matrix failure cannot suppress focused evidence.

## Offline signing, without uploading

After the candidate passes the release gate and independent audit, use a trusted
signing environment with JDK 21, Android SDK 36, and the existing Play upload key.
Obtain the highest versionCode already used across Play tracks and the **upload key
certificate** SHA-256 from the App integrity page. Do not copy the app-signing
certificate instead. Do not send or commit the keystore or passwords. Supply the
four RELEASE_* environment settings via the trusted environment, not this repo.
Then run:

    bash repair_audit/final_release/prepare-signed-aab.sh VERIFIED_COMMIT PLAY_MAX_VERSION NEW_VERSION UPLOAD_CERT_SHA256

The command only produces local artifacts; it never uploads to Play.


### One commit, all release matrices

Changing this gate on `integration-rc123` requests all the required Android,
visual, Roman, Hunter, WASP-126 and international catalogue workflows on the
same commit, even if a path-specific workflow would otherwise skip the
candidate. This changes neither the matrices nor their assertions.

Current candidate includes the d298da4 follow-up evidence in
[Native cadence and persistent catalogue follow-up](../limitations/DEC21_NATIVE_AND_RESUME.md).
Any queued, absent or skipped workflow is **not verified**. No release is
published or signed by this gate.


Validate the [sensitivity and segmented-storage candidate](../limitations/DEC21_SENSITIVITY_AND_SEGMENTS.md)
on the exact same commit, including the native-cadence controls, resumed
Horizons, process-restarted OGLE and NASA disk browser.

For the ephemeris/correlated-noise candidate, run all nine gates at the same
commit. The TOI-1338 three-body forecast is a documented out-of-fit negative
control; the workflow may reproduce that negative result without meaning
the method has become a validated circumbinary search. See
[Ephemeris, covariance and archive checks](../limitations/DEC21_EPHEMERIS_AND_CORRELATED.md).

For the multisector follow-up, keep validation observations out of fitting
and distinguish scientific non-detections from test failures. Use the
[queue diagnosis and replay tool](CI_QUEUE_2026-12-21.md) instead of treating
a workflow dispatch or its incomplete first page as a green CI result.

Run the full gate on the exact [disk-backed combined catalogue and external-holdout candidate](../limitations/DEC21_DISK_AND_EXTERNAL_HOLDOUT.md). The mixed density and indexed point browser must both be exercised by the visual test; cached named-object evidence is not a live SIMBAD TAP pass.

Recheck the complete matrix after the mixed-catalogue translation fix.
The dashboard reuses the canonical case-normalized “loaded records” entry
instead of adding a second differently capitalized translation. Keep both
existing collision assertions enabled; the exact candidate must pass them
before declaring the local JVM or localization gates clean.

For the [persistent-scope candidate](../limitations/DEC21_PERSISTENT_SCOPE_AND_PHYSICS.md),
require exact-SHA visual and instrumented evidence again. Reopened persisted
indexes do not waive raw source provenance. A bright validated known-planet
benchmark does not authorize promoting other targets or adopting uncalibrated
FAP. No publication is performed by these checks.

## Cumulative review after cca340c

The audit after cca340c additionally checks exact source identity for TESS
pre-report provenance, a bounded mixed Archive view and explicit SIMBAD
provider fallback. Report local JVM/build/lint and exact-commit Android
evidence separately. A queued job is not a pass, and a working named-object
Sesame resolution does not establish that spatial SIMBAD TAP is operational.

## Reference-first scientific acceptance

The experimental comparisons in `repair_audit/reference_methods/README.md`
are research-only. They do not replace the exact-commit Android matrix,
qualify a detection engine for deployment, or transfer an official Kepler
statistic to an uncalibrated TESS search.

## Exact CI matrix precheck

`python3 repair_audit/final_release/audit-ci.py --require-sintesys-matrix <full-sha>`
returns a nonzero result until all 10 required workflows and 60 named
configurations on `integration-rc123` have succeeded. Each workflow uses
its latest observed run and pinned attempt. The SPOC DVR replay checks values
imported from official MAST products; it provides no local or survey FAP. A missing, duplicated, skipped
or queued configuration is evidence of an unmet gate, not a pass. Update
the reviewed expected matrix when deliberately changing CI coverage.
The command neither signs nor publishes and does not replace scientific,
physical device, or artifact review.

## Disk browser and timing diagnostics

Require all ten workflows on this revision, including official SPOC DVR archive import. Generate the requested coverage
denominator in a fresh directory with
`python3 repair_audit/final_release/device-coverage.py /tmp/new-device-matrix`.
This blank matrix expands all 148 inventoried surfaces over 1,344 device
configurations (API 30–36 including 32, six base widths, two orientations,
four languages and four font scales). It cannot import a pass from an older
build or equate navigation with successful rendering. The existing CI matrix
samples only a subset. Physical AR, background execution, low-memory,
billing and Play version/signing checks still require separate evidence.
[Timing and quarter-alias experiments](../reference_methods/README.md)
remain offline. A positive ASAS-SN fixture cannot clear a SIMBAD outage.


## Local signing enforcement

Gradle builds the release only **unsigned**. It does not configure a release
keystore from the environment, and Android Studio/AGP injected signing
settings are refused. The supported local path is `prepare-signed-aab.sh`.
It requires a clean checkout and a fresh successful exact-commit CI query
before any signing material is checked. Pending, missing, skipped or failed
jobs, and unverifiable GitHub responses, block it.

Gradle and the bundle verifier are invoked without the four signing variables.
The script verifies the unsigned bundle first; then
[Android's documented separate signing step](https://developer.android.com/build/building-cmdline)
uses [JDK jarsigner](https://docs.oracle.com/en/java/javase/21/docs/specs/man/jarsigner.html)
with passwords referenced by environment variable name, not value on the
command line. A signed output is made available in `.release-output/` only
after the requested upload certificate is verified on every payload entry
and bundle/package/version checks pass. An already accepted output is not
overwritten. This is the repository's supported process, not a way to control
someone who has the key and changes the script or signs outside the repository.
Independent device and scientific checks and Play Console review still apply.
The script does not upload to Google Play.

To prepare an unsigned candidate, run `:app:bundleRelease :app:lintRelease`,
followed by `repair_audit/planet_hunter/verify-release-bundle.sh`.

## XILON photometry acceptance

The release candidate must pass the WASP-126 workflow's additional pinned
TIC 110996418 / TOI-5171.01 sector 46 LC FITS regression and the folded DVT
DIP/SPARK resolution and target-ownership regressions. Use the same release
candidate SHA for the entire ten-workflow matrix. The two paths are reported
separately in [the reproducible photometry evidence](../xilon_photometry/PATCH_VALIDATION.md).
The single-sector benchmark is not an independent set of observations, the
scores are not calibrated FAP, and the benchmark does not clear device or
scientific release gates.

## Autonomous discovery acceptance

Treat a blind BLS flag as a measurement to review, not a discovery. The
[fixed-cohort pilot](../blind_campaign/README.md) records real FITS provenance,
chronological inputs, catalogue coverage and negative controls. The new
Hunter campaigns preserve separate cursors, and their period search and
residual masks use discovery photometry rather than a catalogue ephemeris.
The catalogue-free roster label refers only to the named checked sources,
not to all archives or prior human analyses. The mobile campaigns and
physical device constraints still require instrumentation evidence. Do not
sign or publish this revision until the full release gate passes.

The [cumulative science correction](../science_correction/) requires the same
Android/API and astronomy matrix. Host-only production FITS and injection replays
do not establish Android completion, detector-wide sensitivity or a calibrated FAP.

The [autonomous signal-review lot](../planet_hunter/autonomous_vetting/) adds
selected-sector TPF diagnostics, persisted field receipts, and a real FITS/process-restart
CI check on API 35. Validate the same 60 jobs. Host evidence is not an Android
campaign or a justification for releasing an unsigned candidate.

The [new cumulative science/software ledger](../planet_hunter/lot_scoped_policy/README.md)
records the exact orbital association, paired-window scope, log-grid resolution,
Gaia listing identity, on-disk diagnostic integrity and recovery-session changes.
The application source/test tree first appears in `fd82e49abea433545d5d1ecf60ead97aececc359`. For those exact
sources, all 569 JVM tests passed (no failures, errors or skips); 14 Python
release checks passed; the debug APK built (SHA-256
`d424b0e9277ffccc30b2e2df9b546df6c1b6940f05d186343629535a40e32228`)
and Android test Kotlin compiled without executing instrumentation here.
This documentation-only release-gate refresh triggers all ten workflows on
one audit commit, including the path-scoped Roman and official SPOC jobs. A
queued workflow or a host FITS replay does not clear the Android release gate.

## Audit independent SCI-001–523: primul lot de reconciliere

See [cumulative evidence register](../audit_registry/README.md). Local/JVM
results, publicly reproduced observations and Android execution are different
evidence levels. The release gate stays closed while required Android
observations, scientific validation or CI are pending. In particular, keep the
live WASP-12 archive route checking that VOTable remains available and ground
report controls do not accept TESS photometry. For MAST, period proximity may
order choices but cannot select a TCE or transfer official SPOC statistics.

## Hunter FITS delivery and BLS resume consistency

The [Hunter transfer replay](../planet_hunter/TRANSPORT_RECOVERY.md#file-delivery-and-recovery-validation)
and [checkpoint validation](../bls_checkpoint_semantics/README.md) are local
checks, not a replacement for the complete, exact-commit CI matrix. Keep the
dedicated FITS Android tests and the Android process-restart check. No local
FAP, confirmation, release AAB signing or publication follows from these checks.

## FITS disk routes and science/transport guards

Review [the scoped FITS disk migration and scientific checks](../fits_disk_routes/VALIDATION.md).
Keep exact-SHA Android/API, visual, scientific and release verification required.
No local FAP, physical mount certification, signing or publication.

## Provenance and scoped SCI-001–1276 acceptance

[Integrated audit and limits](../audit_registry/lot-1276.md). Intake and static
Kotlin inventory are not completed audit or Android runtime evidence.

## Observation-time and orbital identity integrity

[Temporal evidence, TTV, catalogue and Terra checks](../audit_registry/lot-temporal-evidence.md)
must be distinguished from actual application coverage or calibrated false-alarm probabilities.

## Subsystem validation checkpoint

See [evidence and remaining coverage](../audit_registry/lot-subsystems.md). The engineering lot does not authorize signing or publication.

## Hunter evidence lot

See [FITS custody, held-out timing and export evidence](../audit_registry/lot-hunter-evidence.md). This requires exact-commit CI; it does not authorize distribution.

### Transit radar science integrity follow-up

The baseline `72f39c7` curated radar audit is documented in
[`repair_audit/transit_radar`](../transit_radar/README.md).
The app withholds alerts for incompatible/unknown timing and uses only coherent
published ephemeris rows for the curated estimates. The independent Astropy clock
comparison is not Android instrumentation or a bound on timing uncertainty.

### Observation planner time and coverage

[Transit planner audit](../transit_planner/README.md): explicit site and
display zone, independently inverted UTC endpoints, labelled sampled visibility,
and prefiltered NASA row counts. Host regressions do not replace device UI
instrumentation.

### Statistical diagnostics integrity

[SCI-1139–1145 audit](../statistical_diagnostics/README.md): matched-comparison
inputs for BIC diagnostics and a tested standard-normal diagnostic kept
separate from calibrated BLS false-alarm probabilities and planet claims.

### Official SPOC provenance receipt

[Archive import and receipt evidence](../dv_archive/OFFICIAL_SPOC_BOOTSTRAP.md):
the Android document picker writes an exactly keyed, byte-verified JSON receipt
only after successful official archive verification. The host replay and unit
tests do not substitute for physical Android document-provider validation.

- Cumulative ledger and phone-only boundary: [evidence and census](../audit_registry/lot-census-2026-12-21.md).

- [Hunter sensitivity scope and unpromoted signal evidence](../planet_hunter/SENSITIVITY_RECONCILIATION.md).

- [Lotul cumulativ Hunter, proveniență și FAP](../planet_hunter/FINALIZATION_LOT1.md).

## 7a791f1 candidate evidence and full matrix request

Application tree from 7a791f1b541598aa772c0e427db61feff5bb01f1. This gate
update requests the path-filtered visual, international and SPOC workflows
alongside the other exact-commit checks. A queued workflow is unverified.
The candidate remains blocked for publication.

- 700/700 JVM debug tests, 46/46 Python tests in the five suites listed in
  the preceding native-review audit, 0 lint errors and 39 warnings. Both
  debug and instrumented APKs built. The additional UsableSpace warning in
  HunterMastIndexCache concerns a conservative cache-only storage check.
- The [stream and residual experiment](../planet_hunter/STREAM_AND_RECOVERY.md)
  preserves control failures. Local FAP remains unavailable. Both saved
  SPOC TCE exports passed verify-spoc-export.py against re-downloaded XML
  for TIC 307210830. This does not rerun the Android importer.
- Unsigned bundle 71, com.syntesys, API 30–36 passed bundletool 1.18.2 and
  the repository preflight including native alignment. Used the cached JAR
  with the pinned SHA-256, substituting only the download in a scratch copy.
  Local build hashes follow. Signing and Google Play upload are excluded.
    a8e124c3982ff79eea5fd4a30d29253bc1c48f0476549b112979794eae931ec1  SINTESYS-7a791f1-debug.apk
    d81ce89b969969fef0fe52bd9cebbd6b4bb5ac292e7ac55baf5f1b12aa148c9a  SINTESYS-7a791f1-unsigned.aab

The requested matrix has 149 surfaces across 1344 configurations, 200256
rows initially NOT_RUN. Require actual captures, Android runtime tests,
phone acceptance, billing and Play version comparison before signing.

## Resume after a32a2a6: evidence integrity and retry recovery

The Hunter origin backoff file is advisory and separate from the verified FITS
prefix. An empty, nondecimal or overlong deadline is discarded, not retried as
a persistent storage failure. Well-formed future Retry-After deadlines and the
ETag/size/hash binding of the FITS prefix remain in effect. The loopback
regression proves exact reconstruction with HTTP 206 and If-Range after each
of these three corruptions. This is a JVM transport test, not a physical
device/reconnection test.

Both visual workflows now check actual screenshot dimensions against the
requested 160 dpi viewport; matching font and orientation alone cannot pass.
They reject missing capture receipts, conflicting repeated receipts and PNG
dimensions that disagree with the claimed geometry. This is in addition to
all existing route assertions. An exact viewport is not a verdict on UI
state, legibility or Android coverage. Run the independent host regressions
with `python3 -m unittest discover -s repair_audit/final_release`.

The [independent archival panel](../planet_hunter/independent-native-a32a2a6/NOTE.md)
used 12 original FITS. Three previously published periods were recovered
blind in the relevant diagnostic bands, but none passed fixed-ephemeris
holdout. One eclipsing-binary control passed temporal repetition at 40/40
with no phase-control hits. Keep non-planet vetting and production gates;
this panel is not an estimate of completeness or false-alarm probability.

Targeted evidence: the same new transport regression failed on the exact
parent with `Invalid retry deadline metadata` and passed on the patched
production source; the full standalone transport suite passed 16/16. All
49 host Python tests in final_release, limitations, reference_methods,
residual_replay and roman passed. Both host visual shell scripts passed
`bash -n`. The exact parent matrix exposed 60/60 named jobs on ten
workflows at 02:06 UTC, all queued without an assigned runner. No Android
device result or signed artifact is established by these checks.

## Frozen product scope and acceptance

See [the finite release checklist and deduplicated audit census](ACCEPTANCE_FROZEN_RO.md).
No new features or research-only engine rollout, no signing or publication.
Correct existing active defects and preserve legitimate limits. Completing a
host build, producing an unsigned artifact or recovering a diagnostic period
does not clear the Android, independent scientific or physical-device gates.

The accepted freeze follow-up is restricted to the same A1–A7:
[reconciliation of 976 pending intake IDs and 21 Hunter entries](ACCEPTANCE_FROZEN_RO.md)
and [physical/account-only instructions](CE_RAMANE_UTILIZATORULUI_RO.md).
Request the complete ten-workflow matrix on this candidate without changing
the gates. The reviewed remaining Hunter limits are disclosed, not relaxed.

## Paired TESS and Room 13 checkpoint, 2026-12-22

Parent ae1a73a. Debug application and instrumentation APKs compiled. 737 JVM tests in 192 suites, zero failures, errors or skips. 63 Python unittest cases passed across residual_replay, limitations, final_release, reference_methods, roman and two TESS index suites. Separate SQLite deletion checks and audit_registry/verify-tic-v13.py passed. No device claim. Re-run the workflow matrix on this tree.

* Room 13 preserves TOI identifier, radius, temperature, insolation and update metadata on new writes. Null historical values stay unknown. Mixed join v4 forces cache refresh. Numeric filters use catalog radius first. The local backup writer streams ordered pages into a same-directory staging file; the String endpoint still requires memory for its return value.
* See ../planet_hunter/third-paired/README.md and manifests. The third-phase harmonic check is a conservative review route. No additional planet passed on the subsequent cohort. Catalog veto still required. A measurement-only recovery path for partial uncertainty arrays is restricted to native paired review. No FAP or new sensitivity claim.
* 965 pending and 172 partial audit identifiers. One experimental requirement remains. No release sign-off. Physical camera, purchases, background operation, device performance and visual matrix still require execution.

## Astropy native checkpoint

Verify all four packaged libastropy_bls.so binaries and Astropy-LICENSE.rst. Run AstropyBackendTest on devices; host replay alone does not certify ABI loading. See ../planet_hunter/astropy-native/README.md. 737 JVM checks passed. Android instrumentation compiled. Scope remains review only. No release authorization.

The audit routing table covers 1276 IDs. route-intake.py assigns work categories without inferring test verdicts. Shared test names point to the same regression, not independent samples. The 67 added VERIFIED_PROTECTION entries identify the parent where those tests already existed; they are not new repairs. 562 pending IDs lack individual source descriptions.

## Common Kernel–Astra candidate, 22 December
Revalidate all ten workflows on the exact new candidate after the shared 1d4e7c8 merge. [Independent Astropy and fixed B comparison](../planet_hunter/independent-astropy-grid-20261222/REPORT.md) does not justify replacing the production search. Corrected periodic review revision and actual test-harness defects; no FAP, no promotion changes, no catalogue migration changes. See [final acceptance evidence](ACCEPTANCE_COMMON_20261222.md). Device and international service failures must remain failures until genuinely verified, and TLS must remain intact.

## Frozen product acceptance follow-up, 22 December

User approved keeping the common scientific engine and stopping the full-grid
research direction (no demonstrated gain on the independent sample).
The next candidate addresses only archive card layout, exact running build
identity and history-safe updates, in addition to the prior CI repairs.
All ten workflows must run on the exact candidate; the latest APK and unsigned
AAB must be built from its clean checkout (not a dirty pre-commit tree).
See [follow-up acceptance scope](ACCEPTANCE_PRODUCT_20261222.md).

## Exact legacy TLS compatibility follow-up
Retest all ten workflows. API30 STScI failure is attributed to the old platform
trust store based on archived chain and image dates. [Scoped compatibility
evidence and controls](STSCI_TLS_LEGACY_20261222.md): standard TLS and hostname
checks remain intact; API34+ trusts only updated system roots. No fake catalog
success, no scientific changes, no release authorization.

## Definitive functional closure lot 1 (22 December)
Run the complete ten-workflow, 60-job release matrix on the exact candidate
containing [the targeted Roman, Terra, cosmology and archive integrity repairs](definitive-20261222/REPORT.md).
No test assertion or threshold is relaxed. The residual LHS scientific
benchmark and SIMBAD provider outage retain their actual failing verdicts
if repeated by CI; the product is not described as fully scientifically
validated. This gate still does not sign or publish.

### 22 December cumulative blocking-check follow-up
Candidate cf48d5f4591ec059fd1e86157dfee600bbc5c434 APK run 51143694160
passed 793 JVM tests (0 failures/errors/skips), lint 0 errors/56 warnings.
The exported debug APK is 86,090,781 bytes, SHA-256
108d7aea0c1060e48f36f435d948f6b64c1fabf04c0c52a21dd693db3d6731d6;
its archive digest, v2 debug signature and exact source SHA embedded in DEX
were independently verified. Not a signed release AAB.

Visual run 51140499038 on 2859617 exposed the out-of-domain cosmology chip
nested in horizontal scrolling (candidate assertion line 590), most often
on smaller and enlarged-font displays. Place that existing chip on its own
vertical row without changing its selection or physics; the existing real
tap and warning assertions remain intact. Baseline-only failures remain
baseline evidence. In one focused 393dp form test, Pixel Launcher ANR
occurred before the workflow script began and the IME assertion then timed
out; do not suppress the failure or misattribute it to the app. Recheck
the existing route on the final exact CI commit.

The live WASP-12 test on one candidate emulator returned no verified FITS.
Preserve the exact SPOC product and every FITS check; use official STScI
archive transport with the official MAST file API as transient-error
fallback, retaining the actual source URL and SHA-256 in observation
provenance. Both URLs plus the STScI alias returned HTTP 200 on the host
with 1,926,720 identical FITS bytes (SHA-256
bf74a16f6e0c40b693a66de922e142d446cb44cee5bb7f26843062e436957f63).
Trust failures, rate limits and data/identity failures remain non-success.
Host TessArchivePhotometryTest 3/3 passed with original normalization
and ground-export tests; full application/Android validation still required.

See [actual worker recovery](../planet_hunter/hunter-sensitivity-20261222/device-resume-2859617/README.md).
The independent FAP/FPP/NFPP scientific acceptance remains open and no
local probabilities are enabled; the preceding measured weak-signal
sensitivity failure and false-positive challenge remain in the scientific
dossier. Reproduced GERBLS correction and validated existing diagnostics
cannot establish combined-engine superiority or a calibrated conditional
probability. Do not sign until science and every release gate pass.


## Exhaustive Actions audit, 23 December 2026

The [25-workflow inventory](WORKFLOW_MATRIX_20261223.tsv) records the most recent
observed runs, exact source SHA, job and artifact links and prior evidence when a
new run is pending. All 25 registry entries are active; the 94 reachable
integration workflow-path commits and three main workflow-path commits did not
reveal additional workflow filenames. This is coverage of reachable history,
not deleted or unreachable branches. Successful historical research runs are
not proof of current release or calibrated FAP.

The user explicitly requested the Gaia live regression in the **same candidate**.
Add the existing Gaia live audit (both DR3 and DR4 required) to the exact-commit
precheck and to this gate's push trigger. There are now **11 mandatory workflows
and 61 jobs**, not 10/60. Keep the 14 other historical/diagnostic workflows
inventoried; do not re-run obsolete negative research merely to produce a
green badge. No test threshold is weakened. Local amended audit-ci unit suite
passed 10/10, including absent Gaia, missing/duplicate/skipped and mixed-branch
controls.

Predecessor evidence: e590e8d Android real FITS API30/35/36 passed; the API35
TOI-4528 archived-event replay actually ran, verified 12 fixture hashes on-device
and emitted the checked replay receipt (run 51230899474). 8cabaf4 international
catalogues succeeded (run 51232873895); SIMBAD first mirror timed out, IDIA
returned 5 positional rows with end verified; no positional row is orbital
identification. 26e62e6 Gaia live passed (run 51234360295, job 158255169796),
DR3 23/23, DR4 25/25, no duplicates, two pages and terminal/recount verification
for each. The 26e62e6 build run51234360260 completed successfully (JVM, debug APK and lint; job158255169696), WASP run51234360249 succeeded. All new Android/visual jobs still need execution at the next exact candidate. The existing RELEASE_GATE path filter requests all relevant
engineering workflows once this checkpoint is pushed. Neither this note nor
green workflows establish adequate Hunter sensitivity, local calibrated
FAP/FPP/NFPP, physical-device acceptance, signing, or publication.

## Visual emulator readiness (7c37a06)

Attempt 1 of [visual run 51235713250](https://github.com/Xilonalpha/farafals/actions/runs/51235713250) passed 56/61 release jobs. Attempt 2 passed 60/61 on the same SHA, including the API30 camera preview and Italian 200% portrait/landscape routes. The sole remaining job, [393dp API35 EN 200% portrait](https://github.com/Xilonalpha/farafals/actions/runs/51235713250/job/158397520468), recorded 33/36 candidate routes and a Pixel Launcher input-dispatch ANR at 07:39:21 UTC **before** the app tests. Artifact 17640501331 (SHA-256 `7fc592972e8da18012068215d82fb1cad99bc874a600db9e86daa87a91b62371`) shows the system error modal covering all three failed routes; the investigation fixture was still present. No app assertion is relaxed. The CI-only preflight records the prior ANR, restarts the resolved Pixel HOME before tests, and requires stable actual HOME focus. An unrecovered launcher or any failing app route still fails CI. This change requires real emulator validation on the new exact commit.
The four mocked host contract cases (healthy HOME, blocking modal, non-emulator, unsuccessful start) passed; these are not Android results. Reference: [ADB activity manager commands](https://developer.android.com/tools/adb).

Follow-up ca3f47a: real preflight artifact 17644265426 (SHA-256 `bc253a613502ec9490c57bafcadb306e4da9de0007bd255eb60a0af7bb7d142d`) proves the windows-only `dumpsys window windows` omitted all `mCurrentFocus` records although HOME was visible, `Status: ok`, and there was no ANR. Its conservative check correctly failed, but the diagnostic command was incorrect. Use `dumpsys window displays` for the actual per-display focus (see [AOSP DisplayContent](https://android.googlesource.com/platform/frameworks/base/+/master/services/core/java/com/android/server/wm/DisplayContent.java)); preserve windows-only dumps and fail if focus is absent or not HOME. Host mock now faithfully separates windows from display focus, tests missing field as a failure, and passes five cases. No test or app route is relaxed.

AOSP source checks confirmed `DisplayContent.mCurrentFocus` and `displays` command dispatch for Android 11, 12, 13, 14, 15, and 16 release tags. All five mocked cases remain separate from real emulator execution. The international live test at ca3f47a correctly failed: provider probes timed out on two SIMBAD mirrors and Strasbourg returned 404; a later independent exact bounded IDIA request returned HTTP 503 and Harvard timed out. No unavailability was relabeled as an empty result or success.

## Imported ground photometry and single-event coverage regression

The tabular importer resolves observational time, flux and uncertainty by named schema; metadata-declared AAVSO records retain their defined column ordering. Headerless input is restricted to the documented two-/three-column format. Phase and calculated model columns are never substituted for observed flux; missing uncertainty remains unknown and declared time/unit conflicts fail closed. Explicit EXOTIC Rnflux airmass correction is applied once to raw AAVSO measurements, not to final CSV. The local periodic route preserves declared time scale and rejects mixing calibrated and uncalibrated Vision epochs as an orbital search.

Single-event BLS removes the arbitrary one-third/50-sample window cap; scans bracketed windows within an observed contiguous segment, retaining the existing 7.1 SNR and dipped-cadence criterion. It does not infer a period from one event. Multi-epoch BLS retains physical phase-width and distinct-epoch constraints rather than imposing a universal sampled fraction. Coverage metadata and localized labels distinguish no eligible bracketed window, index-only, unavailable, and bracketed analysis. These changes do not calibrate FAP or imply planetary confirmation. The separate Hunter FITS BLS/residual/isolated-dip path is not routed through these changed methods; historical negative results are not automatically void. New regression fixtures are entirely artificial and no third-party community data are included. Actual Android API 30–36 instrumentation must execute both new semantic-import tests. All release workflows must pass on the same resulting commit before technical acceptance; independent scientific calibration remains open.

Follow-up contact-coverage interpretation: a synthetic observed dip with an ingress already underway at the first exposure can meet the search gate; brighter flanks are not proof of baseline outside the physical transit. No blind result is labeled complete contact coverage. A separately supplied expected contact interval in the same declared time system and a declared maximum sampling gap can be evaluated **after** the unchanged blind detector. The contact-coverage result distinguishes unverified, outside the expected window, partially sampled, and expected window sampled; even the last is a model-dependent sampling statement, not a proof of contacts or physical T14. A missing window never creates a period, and comparing an expected window never changes the blind detection result. New synthetic JVM/Android regressions exercise this distinction. No change to the Hunter numerical gate; no new FAP.

## FITS timing integrity regression

Ground-image timestamps with explicit ISO local offsets are normalized with a validated calendar and the existing astrometry TAI-UTC table, not a fixed modern offset for historical data. FITS datetime syntax normally has no zone suffix; explicit camera offsets are a documented compatibility path. The observation start plus measured EXPTIME/2 is JD_TT only, never BJD_TDB. UTC, TAI and TT are distinguished; unsupported references and conflicting timing cards preserve the image but prevent an absolute epoch. MJD-OBS/JD-OBS start cards preserve their printed precision; where supplied alongside DATE-OBS, disagreements beyond that precision fail closed. Bare JD and BJD_TDB are retained as raw metadata, never silently shifted or relabeled. Historical pre-1972 UTC, numeric UTC leap-day timestamps with ambiguous convention and UTC dates beyond the verified leap-second horizon remain unsupported. Sources: [FITS Standard 4.0 ch. 9](https://fits.gsfc.nasa.gov/standard40/fits_standard40aa-le.pdf), [USNO leap table](https://maia.usno.navy.mil/ser7/tai-utc.dat), [IERS Bulletin C 72](https://datacenter.iers.org/data/html/bulletinc-072.html).

TESS LC/TPF share validated TDB/BJDREF time-coordinate logic; no second TIMECORR, Roemer delay or half-exposure shift is added. Explicit non-midpoint or malformed TIMEPIXR is rejected until the product's bin geometry is supported. New local JVM regressions passed: 6 ground timing/metadata cases and 4 TESS time-coordinate cases. Public TESS checks on 41 LC products and one TPF found identical before/after results; the frozen 360-star historical numerical campaign was rerun on the predecessor and every one of its 720 original products meets the new midpoint rule. This is not a calibrated FAP or whole-worker result. Third-party ground observation files and derived individual measurements are not included in the repository. Android instrumentation must execute the new timing regression with the existing three tests on API 30–36. Kepler/K2 BKJD is not silently treated as TESS data. No significance threshold is changed and no release status is implied.

## Exoplanet Watch JSON import

The existing photometry input accepts the published tabular JSON schema with explicit BJD_TDB, RNFLUX and ERROR headers. The strict streaming reader selects named observational fields, not auxiliary phase, fit, airmass or UTC fields; it neither applies a model-conditioned trend automatically nor shifts published BJD_TDB. Invalid or conflicting time units fail closed. JSON structure or auxiliary columns cannot move later cells into flux/error positions. Exact repeated measurements contribute once; conflicting measurements at one epoch are excluded. The common CSV/AAVSO normalization and search remain unchanged. Third-party/archive JSON does not establish own-ground provenance or eligibility for official uploads. Standard AAVSO Extended magnitude/JD files and parameter-report JSON are not treated as relative-flux BJD photometry. Existing dialog labels are localized in four languages. The four new synthetic JVM tests and seven existing semantic regressions passed locally; new Android instrumentation must execute on API 30–36. No science gate or statistical threshold was changed. No community observation files or individual derived measurements are distributed in this repository.

Ground FITS comparison selection previously had no active ensemble in the actual ingestion path: it silently recorded target-only aperture flux. Until field registration/association is validated for that path, selected comparisons now prevent raw-only samples being appended; the existing curve is preserved and the comparison can be deselected for explicit raw photometry. A selection/aperture change during image computation invalidates the append rather than mixing sessions. The existing differential engine's conditional error propagation now uses raw observed ratio units rather than display-normalized units and retains unknown error when source SNR is not calibrated; both new JVM cases passed. This is not a calibrated differential light curve or a new tracking algorithm. Never activate an unverified registration policy solely because an example has lower scatter.


## 23 December: exact release-matrix follow-up after dcf4b1e

On 7fbd39a the general instrumentation reports filtered 42 dedicated methods on
each of seven APIs (294 records). Reconciled exact-SHA completed dedicated
runs cover 273 method/API pairs; the missing 21 are five WASP-12 display cases
(API30–34), four Hunter live-start cases (API31–34), six autonomous
prepare/restart cases (API30–34 and 36), and six duplicate-event replay cases
(the same six APIs). The existing Hunter FITS workflow now requires the strict
live/restart/duplicate receipt on all seven APIs. The existing visual matrix
adds the WASP-12 route to one already-present configuration on API30–34,
retaining the original Romanian and API36 controls. The exact-commit gate
therefore requires **11 workflows and 65 jobs**; a missing API is not success.
No test is disabled or counted as passed because of an assumption filter.

The six previous visual failures are distinct: three setup screens held HOME,
two focused routes passed their instrumented assertion but an emulator launcher
ANR remained, and one focused form timed out waiting for the real IME. The
preflight now waits for genuine provisioning and resolves HOME dynamically before
and after resizing with Settings foreground. It records boot/preflight and route
ANRs, fails on observed system errors, checks the enabled default IME, and
captures live-window diagnostics if the unchanged eight-second IME wait fails.
Host mock preflight tests and shell syntax are not a substitute for passing
emulator evidence. No IME assertion or system-failure criterion is relaxed.

The preceding dcf4b1e change keeps A-only refinement as review-only with sealed
A nomination and fixed B evaluation, and adjusts SIMBAD request deadlines
without changing provider/TLS validation. It did not trigger four path-specific
workflows by itself. This gate update requests all 11 on the resulting exact
candidate; neither predecessor CI nor uncalibrated numerical evidence counts as
publication acceptance. No signing or upload authorized by this document.


API34 expanded Hunter exact f732260 failure identified an old emulator trust store: missing the already independently verified SSL.com root, with host TLS chain valid. The existing narrowly scoped archive.stsci.edu public root addition is extended through API34 only; API35+ remains system-only. See [specific compatibility evidence](STSCI_TLS_LEGACY_20261222.md). All hostname/chain validation stays mandatory. Runtime success is not claimed before the exact new matrix passes.


API36 393dp/200% exact f732260 visual job158613443735: all 36 candidate routes and 136 PNG/receipt pairs passed, but phase exit 1. Artifact17668198763 SHA256 280546eb94917cc4916df89f7c7d25088eba1056013ab9c5c776ba4712e81c7c verifies the identical single Google Play Services persistent ANR at 13:34:51.498 in baseline logs and candidate logs, with no new candidate event. The default logcat clear did not isolate the events buffer. Preserve baseline event evidence and failed baseline verdict, explicitly clear events only between phases and record the fresh boundary; any remaining or new ANR/crash still fails the candidate job. No candidate route assertion or preflight/system failure policy is relaxed. Seven focused visual jobs including the original forms timeout now passed on f732260; the API34 WASP12 real archive import failure matches the missing trust-anchor evidence above.


API35 320dp/200% exact f732260 visual job158613443949: before and after each 36/36 route assertions, no ANR; artifact17668544707 SHA256 34520442871bbb79192f2b6b4b7fa2a8f254c45491114235b3fe7b3ee7c10e9f shows the candidate final screenshot tar cut short (Unexpected EOF, then device offline twice), zero PNGs copied and capture geometry missing. Replace end-only bulk tar in the full matrix with an incremental, SHA-256 verified whole-inventory checkpoint after each route, copying only new or changed files from the exact debuggable app evidence directory. Keep route timeout, actual screenshots, geometry assertions and strict final complete-inventory requirement; an unavailable final receipt fails. No device evidence is deleted, corrupt or partial bytes never replace verified files. Three new host mock contract tests and shell syntax pass, actual emulator transport validation pending.

## 23 December: measured source identity and revalidation of the exact candidate

The previous b64f728 technical candidate completed 10/11 mandatory workflows,
64/65 jobs, including 35/35 visual configurations, all 294 dedicated method/API
pairs, 245 general Android instrumentation executions and 832 JVM tests. The
strict SIMBAD live check alone failed after documented official provider
unavailability; it remains a failure, and TLS and completeness gates remain
mandatory.

Commit 85aa27c separates intended FITS OBJECT metadata from an unverified
measured sky source. The need was established by a reproducible astrometric
review of a real mispointed field and comparison-star identity drift. Prior
code could export the intended header object as measured target and host in a
generic VOTable even when origin was UNKNOWN. Raw flux and timing remain
available for exploratory measurement; the intended header is retained
separately, target/host are not asserted, and formal ground exports remain
blocked pending identity. The added deliberately constructed FITS regression
and backward-compatible JSON test preserve the old eight tests and pass ten
standalone exact Kotlin/JVM tests; the amended instrumented PDF test awaits
Android execution. No private observations are committed, no new astronomical
algorithm, admission threshold, probability, signing or publication.

This gate update is necessary to run every mandatory workflow on this exact
resulting commit, not just the four path-specific workflows activated by
85aa27c. The previous technical candidate remains reproducible; its success is
not silently inherited as a new candidate's result.

## 23 December: retrospective measured-source identity

The prior correction prevents new ground FITS header labels from becoming
measured sky identities. This follow-up covers already stored automatic
research summaries: legacy and ambiguous Vision-derived entries are read
as source-unverified in the archive and share/export routes. Original
Room rows, labels, raw JSON, bookmarks, and recorded verification flags
are retained as historical evidence, not silently rewritten. No schema
migration is required. Six exact host regressions and five historical
SQLite schema fixtures passed. Other documented origin routes are not
blanket-reclassified.

Hunter is a separate archive-identity path, not the ground OBJECT path.
Five historical signal receipts in private exports matched the declared
archive TIC and sector across 18 official original FITS and ten orbital
TCE associations; this is not astrophysical source confirmation.
Historical review/mono records with explicit contradictory FITS identity
or chronology are now excluded from trusted export/notification/dedup
paths, preserving raw evidence and reporting rejected counts. Timing-only
legacy evidence lacking product metadata remains explicitly limited.
Exact standalone Hunter identity/export tests pass 23/23, including
three negative cases failing the unpatched baseline. No discovery gate,
sensitivity threshold, or local FAP/FPP/NFPP is promoted.

The historical ground-field audit cannot establish retrospectively which
star was actually measured without aperture evidence, even where a
plate solution identifies the intended star. No complete old flux series
is newly certified. Device-local historical row counts remain unknown.
No private data is committed. Full build, Room, Android and visual
regressions must run against this exact candidate before acceptance.

## 23 December: legacy export regression fixture reconciliation

The exact fb9ccff APK CI verification report (run 51388488558, artifact
17687393185, SHA-256 803281ba0267da42e9fc1afb65eaba32564253e9664eba3a801911f26de36ff0)
contained 845 JVM tests, with 840 passed and five failures, all in
PlanetHunterEvidenceLifecycleTest. New identity tests 13/13, retrospective
Room 5/5, and research identity 6/6 passed. The old serialization fixture
used first.fits/second.fits and changed TIC without changing both file identities;
these were never valid official Hunter product identifiers. Correct the synthetic
positive fixtures to carry canonical TIC/sector-consistent names and assert
all export diagnostic counts by named column. Preserve every prior assertion's
meaning and add a negative test for placeholder, wrong TIC and wrong sector.

Exact standalone reproduction on the unchanged production classes: 25/30
baseline tests (same five failures), 31/31 after the test-only amendment,
including lifecycle, identity, mono and history suites. Production guard and
scientific thresholds remain untouched. Re-run all mandatory workflows on the
exact resulting SHA. SIMBAD remains separately unavailable in the strict live
check (fb9ccff job 158776580909); not reclassified or bypassed.

## Post-reference scientific correction (24 December 2026)

Run all mandatory workflows on the exact new candidate, including the debug APK,
full Android/API and visual checks. New half-cell phase/frequency review and
joint fixed-A coherence evidence are versioned, separate from automatic
promotion. Scientific acceptance is **not** implied by passing these
engineering regressions. Independent noise-null controls and complete search
family calibration remain unavailable; do not activate any local FAP/FPP/NFPP.
No signing or public release. See [science correction scope](../planet_hunter/POST_REFERENCE_CORRECTION_20261224.md).

## Post-cb54fbb endpoint audit

Re-run the exact candidate release matrix after the scoped Hunter evidence corrections. See [the statistical endpoint audit](../planet_hunter/POST_CB54FBB_STATISTICAL_ENDPOINT.md). No grid receipt or zero-promotion sample establishes a noise-only calibrated probability; the validation and protected populations are not opened for these corrections.

## Post-5e86bf1 scoped evidence and validation protocol

Re-run the same exact-candidate matrices. Review [the independent protocol](../planet_hunter/INDEPENDENT_VALIDATION_PROTOCOL_20261224.md) and [operational receipt/science evidence](../planet_hunter/POST_5E86BF1_EVIDENCE.md). No calibration, signing, or publication is authorized by these tests.

## Post-5d598e7 observed domain and planning evidence

Re-run the same exact-candidate matrices after the scoped provenance, detectability and priority evidence changes. See [the control and mission scope audit](../planet_hunter/POST_5D598E7_CONTROL_AND_MISSION_SCOPE.md). Do not combine mission null populations or claim a calibrated probability.

## Post-62d102c terminal evidence and resumable search

The implementation commit 4909015e92e673291be5935eb39334e2099c6f61
preserves actual operational attempt transitions, verified A/B product and
review bindings, and distinguishes prehistory alert eligibility from a
scientifically certified complete-family terminal score. The heterogeneous
production family has no approved common rankable statistic; all local FAP,
FPP and NFPP remain unavailable. Unsupported probability claims are rejected
from trusted evidence without deleting the original record. The existing
bounded numerical chunks renew only while the real worker wall slice is open;
all scientific thresholds, work checkpoints and acceptance assertions remain.

The scoped integrated JVM regression passed 64/64 tests. A real-FITS
scheduling replay evaluated the same 15,095 trial periods, with byte-identical
spectra/manifests/results, five attempts reduced to one and eleven completed
spectrum replays reduced to zero. This does not yet certify Android API 36
resume performance. All eleven required workflows must now run on the exact
commit containing this release-gate update; a path-filtered partial CI matrix
or a successful JVM/APK result alone is not final acceptance.

The 10,000 reference target audit identified 4,475 metadata-only candidates,
9,978 complete historical scoped A/B replays, 22 incomplete records and zero
independently certified complete noise-null family endpoints. Distinct TIC,
FITS digests, detector group labels, or catalog non-matches do not certify
independence or null truth. The predeclared 10,000/12,000 independent-unit
protocol cannot be calibrated from these results. The 12,000 validation and
290 protected targets remain unopened until the applicable protocol conditions
and explicit owner authorization are met. Keep the existing standard promotion
policy; no calibrated FAP/FPP/NFPP, signing or publication is authorized.

## 25 December: focused terminal evidence and final acceptance candidate

The prior technical baseline `ff68fe13eb1a505bc779b22e709a8e6b40ff1875`
remains immutable, with its own complete eleven-workflow and 35-job visual
verification. It must not be reported as CI evidence on a different commit.
The next engineering candidate `e5747dd20cb97e43df194496d7274176f68924e2`
added evidence of the fixed operational policy before history deduplication,
observational/catalogue branch closure, and conditional occultation/spatial
source proof, with unchanged scientific and promotion gates. Missing evidence
remains unscored. The binary endpoint is an observed operational decision,
not a rankable complete-family maximum, planet confirmation or calibrated null.

### Exact predecessor engineering evidence

The Build Android APK run [51706959980](https://github.com/Xilonalpha/farafals/actions/runs/51706959980)
completed on e5747dd; verification artifact 17818315766 (SHA-256
`a0cf5f7a28d1df5beee1dc58149de2d04426736eb8041c3902c4f0c302971a6a`)
contains exact XML for **877/877 JVM tests**, 212 suites, zero failures,
errors or skips (875 on ff68fe1); lint has 0 errors, 56 warnings. The
receipt tests 18/18, JSON export tests 9/9, and bulk catalogue tests 2/2
passed. The [general Android run 51706959953](https://github.com/Xilonalpha/farafals/actions/runs/51706959953)
passed all seven API30–36 jobs. Per-API XML contains 77 discovered methods,
35 executed passes and 42 assumptions-skips assigned to dedicated workflows:
245 actual executed passes and 294 scope-skips overall, not 539 passes.
The API35 predecessor artifact shows the same accounting. Seven verified
current device-artifact ZIPs match GitHub's published SHA-256 digests.

Also completed successfully at this checkpoint on e5747dd: WASP-126 Kotlin
regression [51706960087](https://github.com/Xilonalpha/farafals/actions/runs/51706960087),
international catalogue live verification [51706960114](https://github.com/Xilonalpha/farafals/actions/runs/51706960114),
real MAST engineering replay [51706959986](https://github.com/Xilonalpha/farafals/actions/runs/51706959986),
and Hunter residual FITS regression [51706960000](https://github.com/Xilonalpha/farafals/actions/runs/51706960000),
including the unsigned, no-upload Play bundle preflight. The real Android
FITS run [51706960117](https://github.com/Xilonalpha/farafals/actions/runs/51706960117)
was still running when this record was prepared; API30–35 succeeded,
API36 remained in progress. This is a timestamped predecessor status,
not the new candidate's CI verdict. Roman, Gaia, official SPOC and visual
were not triggered by the predecessor's path filters; their ff68fe1 evidence
remains historical and is not substituted for exact-candidate results.

Actual e5747dd Android FITS API30 and API31 content-addressed ledgers contain
the same eight precommit target units per API (the same observations are not
independent replication). Three report `COMPLETE_FIXED_OPERATIONAL_POLICY`,
`binaryDecision=0`; four are `INCOMPLETE`, one `OUT_OF_SCOPE`, with null binary
results. The observed spatial lane is skipped after the discovery gate (or
not reached in the out-of-scope case). These are not certified physical nulls
or a FAP denominator; no unknown or interrupted case is counted as a zero.
No actual native first-pass spatial/occultation positive branch was demonstrated
by these ledgers.

### Bounded final regression, not further algorithm development

The final focused test extends the existing Android known-duplicate replay,
without removing that regression or modifying the production detector. It
uses the existing public HAT-P-7 (TIC 424865156, sectors 14/15) real independent
A/B fixture from `repair_audit/planet_hunter/secondary-physics-20261222/`.
The prior frozen reference demonstrated A-only period 2.20449639 days,
B support 8/8 and positive measured secondary contrasts (A 100.619 ppm,
B 216.877 ppm); the existing B morphology warning remains a warning.
The exact two LC SHA-256 pins are added to the existing public fixture
manifest; data bytes are fetched from official MAST, not committed. TPF
checks compare both actual downloaded products with the prior SHA-256
receipts in `repair_audit/planet_hunter/scientific-acceptance-20261222/vetting/`.
The debug-only instrumentation uses the actual application's injected
HunterAutonomousVetting service, fixed-A ephemeris and held-out B, measured
secondary contrasts, real TIC query identity/version and raw decoded provider
hash, exact shipped TESS response bytes, model recomputation, canonical cache
reopening, matched source products and paired TPF evidence. Omitted secondary
inputs remain null, different TIC/products must reject, and unresolved positional
catalogue providers/centroid uncertainty are preserved as unknown, not
contaminant exclusion or PRF confirmation. A successful scoped service
regression cannot certify a whole worker positive terminal endpoint or
scientific sensitivity. This new Android test is pending CI on the resulting
exact candidate; no result is assumed in advance. No new algorithm or module.

### Scientific acceptance remains separate and open

Reference-development injection study: 204 injected cases; mutually exclusive
first-loss accounting recorded 168 at blind period/phase recovery, 13 at A
qualification, 11 at independent B, and 12 matched through the stated
numerical comparison. Matched numerical recovery is not planet validation.
At 50/80/120 ppm the fixed-truth held-out B diagnostics also failed the strict
repeat criterion; this cannot be solved merely by bypassing an A scan or
relaxing B. The 10,000-reference metadata/CDPP audit found all 48 official
sensitivity tables and 20,000 selected TIC-sector associations; median
one-hour CDPP 382.56 ppm, only 1,297/20,000 associations at or below 100 ppm.
This historical official duration-specific noise metric describes available
observations. It does not alone identify blind-search or validation loss,
prove a planet undetectable, measure the mobile engine's completeness, or
calibrate its false-alarm rate. Distinguish observation limits from demonstrated
algorithmic/validation losses, retain negative results and freeze scope;
no unvalidated alternative is activated to manufacture sensitivity.

The 10,000 authorized reference targets were attempted; 9,978 complete
historical scoped A/B replays and 22 insufficient/incomplete, 4,475 potential
metadata controls but zero independently certified complete null controls.
Historical official TPS no-TCE is not a guaranteed astrophysical null, and
the same target observed on multiple emulators is not multiple independent
controls. The whole heterogeneous search has no approved common rankable
maximum or independent calibrated null population. Local FAP, FPP and NFPP
**remain unavailable**, not zero probabilities; no NASA SPOC statistics are
transferred to different local signals. The 12,000 independent validation
and 290 protected targets remain sealed and unopened pending protocol conditions
and explicit owner authorization. No sensitivity/equal-false-alarm advantage,
source identification, or statistical calibration is claimed by this candidate.

### Final exact-SHA engineering gate

Freeze the source after the scoped test and evidence-record update. Require all
11 existing workflows and all named job configurations on the resulting exact
commit; nine path-scoped workflow definitions already include this release
record, and Build Android APK and WASP-126 run for every integration-rc123
push. No workflow definitions, assertions or test exclusions are changed.
A queued, missing, skipped or failed required job is unverified. Keep the
newly scoped dedicated native-vetting receipt as an authenticated artifact,
verify its positive and unavailable-evidence meanings, and do not infer a
worker-wide calibrated result. The debug APK is for owner phone testing; the
unsigned AAB is preflight only. Physical handset/AR, low-memory/background
behavior and Play billing still require separate device/account evidence.
The engineering CI gate and the independent scientific acceptance are distinct;
no signing, release, upload or publication is authorized by this record.
