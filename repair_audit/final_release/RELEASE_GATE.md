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
returns a nonzero result until all 9 required workflows and 59 named
configurations on `integration-rc123` have succeeded. Each workflow uses
its latest observed run and pinned attempt; a missing, duplicated, skipped
or queued configuration is evidence of an unmet gate, not a pass. Update
the reviewed expected matrix when deliberately changing CI coverage.
The command neither signs nor publishes and does not replace scientific,
physical device, or artifact review.

## Disk browser and timing diagnostics

Require all nine workflows on this revision. Generate the requested coverage
denominator in a fresh directory with
`python3 repair_audit/final_release/device-coverage.py /tmp/new-device-matrix`.
This blank matrix expands all 147 inventoried surfaces over 1,344 device
configurations (API 30–36 including 32, six base widths, two orientations,
four languages and four font scales). It cannot import a pass from an older
build or equate navigation with successful rendering. The existing CI matrix
samples only a subset. Physical AR, background execution, low-memory,
billing and Play version/signing checks still require separate evidence.
[Timing and quarter-alias experiments](../reference_methods/README.md)
remain offline. A positive ASAS-SN fixture cannot clear a SIMBAD outage.


## Local signing enforcement

`prepare-signed-aab.sh` now requires a clean checkout and a fresh successful
exact-commit CI query **before** invoking Gradle or inspecting the keystore.
The CI subprocess does not inherit the four release signing variables. Queued,
missing, skipped or failed jobs, or an inaccessible GitHub API, block the
signed build. This still does not waive independent scientific and device
review or Play Console checks. To prepare an unsigned candidate, use
`:app:bundleRelease :app:lintRelease` with all four signing variables unset,
then run `repair_audit/planet_hunter/verify-release-bundle.sh`.
