# Combined detector false-alarm calibration contract (offline audit only)

## Why joint calibration, not independent channel p-values

The event is "the exact frozen worker emits at least one combined candidate
alarm for a noise-only eligible target in its complete registered search
family." Distinct discovery channels share data, residuals, aliases and
selection. They are not independent; multiplying their p-values is invalid
without a justified model. B must confirm an A-frozen hypothesis without
retiming or fitting detection parameters to B. Different B sectors may share
instrumental or stellar effects; separation of products is necessary but not
sufficient for independence.

Two registered options in `combined_fap.py`:

* **FIXED_UNION:** record the actual final alarm bit for each registered,
  decision-eligible channel; OR across channels/slots then compare to actual
  terminal combined worker decision. Count once per target, even when all
  channels trigger. Fixed criteria must be frozen before validation; no
  reference/training used.
* **TRAINED_RANK_MAX:** register a nonnegative higher-is-stronger eligible
  statistic per active channel. Collect complete eligible scores from all
  reachable slots (max over period, duration, epoch, residual, plan, and
  adaptive alternate path). A terminally executed detector with no eligible
  hypotheses uses explicit score absent; this internal ordering sentinel -1
  is not a measurement, likelihood or probability. Freeze per-channel
  training distributions on independent TRAIN units. For target score s_c,
  use h_c(s_c)=#{T_{ic}<s_c}/(n_train+1) and M=max_c h_c(s_c). Ties are
  conservative. These monotone transforms put different detector scales on
  ordinal common scale; they are not themselves scientific FAP. REFERENCE
  units produce full target maxima M after fixing the transform.
  Let q=floor((n_ref+1)*operating_rank), boundary = q-th largest reference M.
  Freeze this rule, hash it and preregister its external reference *before*
  inspecting VALIDATION. Fresh target alarm iff M>boundary. With exchangeable
  null vectors conditional on TRAIN, the strict upper-rank event has
  probability at most q/(n_ref+1), regardless of dependence between channels:
  at most q of the n_ref+1 positions can exceed the q-th-largest score of the
  other n_ref. Ties decrease this number. Split training prevents using the
  same reference both to learn transforms and to claim simple exchangeability.
  A direct empirical max of heterogeneous statistics without normalization
  could let the largest numeric scale dominate; this explicit transform
  avoids that arbitrary scale choice. The archived rule itself must run in
  the worker or exact full-worker replay before final alarm outcomes can
  be treated as operational.

The independent VALIDATION unit is one target (or an externally justified
independent acquisition block represented by a target), not an invocation,
FITS cadence, band, alternate algorithm or transformation. Blocks, TICs,
review records and product IDs/hashes must be disjoint across TRAIN,
REFERENCE, VALIDATION and POSITIVE. All channels are paired on the same
A/B products for a target. Missing slots or unresolved worker states count
worst-case as one alarm in validation; reference/training incompleteness
prevents a boundary. A claimed complete entry with missing scopes, repeated
invocations, invalid hashes, or inconsistent input/source IDs invalidates the
ledger (no conditional result). Only registered scientific branch skip
reasons accepted; network/time/resource failures are unresolved, not skips.
A missing or mismatched actual worker combined decision is unresolved even
if the computed proposed rule is quiet. Shadow channels can be logged but
cannot produce alarms or enter the active rank maximum.

## Exact finite acceptance

Uses the existing audited `fap_marginal_gate.upper_iid`, a one-sided exact
Clopper–Pearson binomial upper limit. For n predeclared eligible independent
exchangeable null units and x alarm-or-unresolved outcomes,
U=BetaQuantile(1-alpha,x+1,n-x), U=1 at x=n. At x=0,
U=1-alpha^(1/n). At 95% confidence n>=299 if no events for U<=1%;
with the stricter historical 97.5% allocation n>=368. For ranked mode preserve
the prior strict 1% plan, 10,000 REFERENCE /12,000 VALIDATION, operating rank
0.7%, ≤98 alarm-or-unresolved counts, and a newly preregistered disjoint TRAIN
population. Exploratory 0.1% requires separately approved 1% same-worker
assessment and prior roster separation; preserves prior 100,000 /120,000,
0.07% operating rank, ≤98. A declared external approval string is not proof
there was genuine approval. Fixed UNION can use a separate prespecified
validation design; it is not justified by retrospectively choosing its
channel thresholds from the validation data.

Positives stay separate; the current harness reports any alarm for positive
controls, **not ephemeris-matched sensitivity**. A scientific study needs
independent positive-event matching, false-positive EB identification and
power/completeness in relevant depth/period/sector strata before release.
Passing a null FAP gate is not proof of high completeness or planet
reliability. A catalogue absent target is not a valid null; injections and
scrambles are separately labelled engineering controls. No number is
reported for unadjudicated scientific controls. Synthetic unit-test fixtures
are allowed only under ENGINEERING_ONLY and can never pass the operational
numeric gate.

If valid per-target tests eventually exist, prespecified family alpha
allocation or Holm/Bonferroni can control multiple-target error without
cross-channel independence; repeated adaptive user-triggered runs require a
new fixed plan or valid sequential spending. This is not a measured
probability of a false alarm across an unknown survey.

## Data contract and reproducibility

Each input is strict JSON with duplicate/non-finite constants rejected; the
exact byte SHA-256 is externally supplied by the caller. Plan registers
commit SHA, complete policy SHA, worker entry point, active/shadow roles,
statistics, invocation slot IDs, fixed scopes and allowed terminal reasons,
finite counts, and target roster. A/B product IDs + content hashes must be
pinned by producer; raw FITS verification and label review occur outside
this structural aggregator. Each target has an independent review reference
and distinct review artifact SHA. Trace entries carry plan input and
source/policy identity, slot, complete/unresolved/policy-skip status,
scope-specific planned/completed counts, eligible score, final alarm bit,
verified raw worker/selection receipt SHA. Both exact raw artifact bytes and
review evidence must be present in root, with path traversal/symlink outside
root rejected. Dynamic internal scopes are allowed but are required to be
complete in the recorded trace; externally audit the source routing semantics
and completeness, not simply the hash or caller-provided counts.

Run `derive` with ONLY development ledger and roster; it rejects validation
units and writes rule file once. Commit its digest externally. Then run
`assess` with frozen rule and validation ledger; it derives rule again from
the exact same development bytes, refuses a mutation and tests actual worker
decision consistency. 
```sh
python combined_fap.py --prior-audit-dir /repo/repair_audit/residual_replay \
 --root /worker-evidence --plan /worker-evidence/plan.json --plan-sha "$PLAN" \
 --development /worker-evidence/development.json --development-sha "$DEV" \
 --rule /worker-evidence/frozen-rule.json
# After independently pinning rule before accessing validation:
python combined_fap.py --prior-audit-dir /repo/repair_audit/residual_replay \
 --root /worker-evidence --plan /worker-evidence/plan.json --plan-sha "$PLAN" \
 --development /worker-evidence/development.json --development-sha "$DEV" \
 --rule /worker-evidence/frozen-rule.json --rule-sha "$RULE" \
 --validation /worker-evidence/validation.json --validation-sha "$VAL" \
 --out /worker-evidence/assessment.json
```
See test fixture builder for exact JSON field names. Tests 15/15 passed
including exhaustive five-position rank-with-ties enumeration, correlated
two-channel OR counted once, shadow no promotion, wrong final decision,
incomplete scope and duplicate rejection, source separation, missing
reference/validation, invalid digests and evidence tampering, explicit skip,
synthetic-label rejection and exploratory-stage overlap.

No release authorization is ever emitted. The output preserves hypothetical
numerical limits for engineering fixtures separately, valid declared-review
conditional screen only for externally adjudicated true-null plans;
operational FAP=null and production_release_authorized=false always.
Neither a self-produced reference hash nor a boolean proves statistical
exchangeability, external peer review, label correctness, or actual
pre-validation chronology. External reviewers must assess the complete
production worker evidence before turning on any estimate.

## Production receipt tranche (scope, not calibration)
The autonomous runner now persists selected-target operational outcome receipts in a separate content-addressed, append-only directory before moving the scientific cursor, then links a distinct post-cursor record. It records exact source digest, plan, verified product hashes and row counts, compact completed/pending grids, preflight or explicit unresolved decisions, saved-vs-before-history counts and catalog eligibility, not notification delivery. Failures before target selection/complete coverage and interrupted sessions cannot be counted as quiet independent null observations. Every receipt declares UNRESOLVED_NOT_FULL_WORKER, NOT_PERFORMED null adjudication, unavailable FAP. The existing JSON exporter streams verified hashed records from disk, reporting missing/corrupt/oversized/unreadable shards and never rechecking FITS bytes. Four standalone Kotlin receipt/reader tests passed. This is a necessary evidence improvement but does not close the entire pipeline ledger contract, nor provide a scientific null sample. CSV remains the existing scientific signal history export. No new UI module or promotion gate.
