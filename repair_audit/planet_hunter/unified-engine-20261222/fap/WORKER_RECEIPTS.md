# Narrow worker telemetry instrument, not calibrated worker endpoint

Patch based on e0e56042ea812b2b1505538b1e64d88cbd444a7b. No changes to
classifier science, search state/path, thresholds, native/physical detector,
candidate labels, history dedup rules, notification policy or catalogues.
The patch records actual current worker outcomes rather than relying solely
on mutable LAST_VERIFIED_FITS / INDEX counters and surviving signal history.

## Producer

State collects verified product filenames, content SHA-256, source A/B lane,
sector, FITS/download/cadence counts only for the selected TIC in the current
attempt (no photometry copies). This preserves identity for both successfully
loaded products and an A product before B fails. Unverified products remain
unknown; their planned names are not substituted for verified hashes.
Each outcome receipt includes factual input identity and its SHA-256 (the
catalog/index/planner source identity already computed by runSurvey), campaign,
seed pair, selected-plan filenames, receipt writer build identity, compact
grid receipts per reported pass/band and pending grid progress,
scientific decision **before** history handling, cursor disposition,
candidate row count, saved-after-dedup count, catalogue-alert-eligible saved
count (not actual notification delivery), and preflight evidence if present.

Precommit terminal outcomes are durably written to separate private
`hunter-target-outcomes-v1` content-addressed files through existing
`HunterSignalHistory.persistUnpromoted` before advancing cursor. Thus no
signal, malformed/unusable data, and policy preflight returns need not vanish
when INDEX is replaced by another target. A postcommit receipt, linked to
precommit SHA, is attempted only after cursor transaction success. Failure
of that second write leaves precommit evidence conservatively incomplete.
Unresolved grid/preflight has its separate stage. For exceptions within
target classify, capture safe diagnostic type if possible then rethrow;
never hide the original failure. Explicit cancellation not counted as quiet.
Global index/roster failure before selecting any target and EB policy
withheld stars are not claimed target-level outcomes. A resumable attempt
can generate multiple records; content identities are never independent
sample counts. Catalogue eligibility before history is not notification
delivery or final astronomical classification.

All outcomes have `calibrationEndpointStatus=UNRESOLVED_NOT_FULL_WORKER`,
`coverageClaim=PARTIAL_WORKER_RECEIPT_NOT_COMPLETE_CALIBRATION_ENDPOINT`,
`nullAdjudication=NOT_PERFORMED`, `fapStatus=UNAVAILABLE_NOT_ESTIMATED`.
A receipt records actual reported grid counts, not unseen branches,
registered full channel family or verified noise-only outcome. This is a
producer foundation for future externally preregistered ledger; no claim
the combined_fap.py protocol can yet authorize this worker.

## Export and tests

Existing Hunter JSON only gains target-outcome receipt array through snapshot
path; CSV unchanged. Reader traverses the 256 possible hash shards with
DirectoryStream, verifies each SHA from the stored bytes against file name,
strictly decodes UTF-8 and validates receipt schema and no-FAP labels via
existing strict object parser. One bounded record at a time (defensive
8MiB in-reader limit; oversized untouched bytes counted explicitly, not
partial results), bad or corrupt local records counted, unreadable shards
counted, writer errors propagate. Export embeds exact original receipt JSON
string for independent SHA verification and separately parsed object; the
digest scope is original UTF-8 file bytes. FITS hashes are recorded but
not rechecked here. A live file scan is not an immutable closed cohort.
No new screen, no new export mode. Existing mono source replay compiler
list updated for new receipt utility.

Standalone Kotlin 2.0.20 compilation and JUnit 4/4 passed: no-signal
still unresolved-for-FAP; dedup and cursor commit link separate; pending
counts remain null and incomplete; streaming reader digest/corruption and
output failure. Both diffs checked against root's independently modified
working tree; full Android integration compile and actual Worker execution
remain for root verification. No source was changed in shared tree.

Final host regression of the exact production JSON exporter (Gson 2.11 and org.json; existing evidence identity/history plus 4 receipt factory/reader tests and new HunterTargetOutcomeJsonExportTest) passed 14/14. Explicit original UTF-8 SHA verification, corrupted/oversized receipt counts, no FITS recheck and no calibrated labels were tested. See export-tests.log. Not Android runtime execution.
