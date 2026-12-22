# Autonomous evidence durability and independent device acceptance

Baseline exact app implementation 7a1dad9a6c8437bca33b61371b2abea6af2f786c:
all six triggered CI workflows success, including live Android 30/35/36,
instrumentation APIs 30–36 and residual scientific matrix. Evidence-only HEAD
19c053834f363ba76e9f25e46f530fc3adff3dc4 contains identical app/.github trees;
all four triggered workflows on that HEAD also success. Exact run identifiers:
51117894373, 51117894526, 51117894401, 51117894457, 51117894398, 51117894246;
HEAD19 51121614573, 51121614660, 51121614850, 51121614538.
Prior JVM test count 787, zero lint errors (56 warnings).
Archived LHS JVM log from artifact 17573467895, archive SHA256
732fc23f1e1d169dd8b64ad01a9f32e8b91661d5c655a384f1f48297283f0e8c:
native-120 short review 45/46→46/46, quarter controls zero, off-phase
0/45; 20s 41/46 partial, same exposure not independent. No promotion change.

## Permanent real Android 15 regression
Exact original single-target receipt and instrumentation are now preserved as immutable
test resources (TIC 15363900; MAST sectors 10/11, 26,533 accepted samples,
6,884 complete first-pass period grid points, no candidate promoted). JVM
test asserts exact artifact hash, structural counts, source revision,
explicit NOT_PERFORMED null adjudication and unavailable FAP.
The live test remains truly autonomous; no target or orbital period is seeded.

## Root cause and correction
Previously a crash or local-write failure after advancing the cursor and before
the terminal outcome file could leave no linked terminal receipt. A failure
could be swallowed and the summary overwritten by the next target.
The cursor transaction now records its exact content-addressed precommit
pointer in the same scope as digest/cursor/candidate storage. Before any next
target, finish the verified precommit-to-terminal transition, with exact
TIC/campaign/pair/input identity and SHA checks. Reopening or retry after
interruption repairs that same record without rescanning a committed target.
An error keeps the pointer, does not create false completion, and preserves
the original evidence. Retrying deterministic bytes is idempotent.
A genuinely changed source digest can still intentionally require a new
scientific evaluation. Notifications remain NOT_ASSERTED, not retroactively
claimed delivered. Android's system force-stop suppresses jobs until app
reopen; no claim that an app bypasses this operating-system rule.

The existing API35 real-network workflow now processes three completely scored
autonomous TICs, intentionally suspends the **fourth eligible scored target**
at the real committed-cursor/precommit boundary (DEBUG-only test hook),
then the external harness force-stops and relaunches the process. It waits
for automatic WorkManager recovery **without** a second START tap, exact
precommit repair, and at least three new distinct fully scored TICs after
the interruption boundary. Device logs and verified receipt bytes are
archived. The test rejects duplicate commits/precommits and actual target
entry at or below the committed boundary. All assertions concern real
evaluations; seven is a test sample, never a production scan cap.
At this report time NEW Android workflow execution not yet established.

## Loss of unpromoted evidence
Existing per-target durable unpromoted history previously was not included in
the ordinary full JSON/CSV export except for the last mutable result.
The existing exporter now streams each verified content-addressed
unpromoted receipt with its original UTF8 bytes, hash, classification and
corruption/oversize accounting. No output pretends FITS bytes were rechecked
on export or turns the receipt into a discovery. Accepted history remains
separate. Duplicate residual-mask dominant boxes and harmonic-only mask
decisions are retained; a numerically failed pass that can be masked only
by prior trusted catalogued timing now persists its failure and fixed
measurements before continuing. Target receipts link to retained evidence
SHA256 values. LEO/ExoVetter phase coverage and Rubble are attached to
fixed-A diagnostics; they are descriptive and not vetted promotion gates.

Focused host JUnit result: 29/29 (exact production receipt, storage, transport,
identity, CSV/JSON exporter, ExoVetter coverage and synthetic test fixtures;
only generated BuildConfig identity supplied as host stub and exact
IsolatedDipMeasurement declaration extracted from production). The new Android
test itself is not executed by those host tests. No FAP, FPP, or NFPP
calibration, no sensitivity/false-positive superiority, and no scientific
publication acceptance are claimed. No thresholds changed.

## Probability status and inventory gate
After the frozen source inventory was complete, the existing target receipt
and export explicitly identified FAP, FPP and NFPP as distinct unavailable
quantities. This is not a new likelihood or calibration. Historical
scientific bytes and the original API35 receipt remain unchanged.
The latest 29 focused tests passed again after these status additions.
