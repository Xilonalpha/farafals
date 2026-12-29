# A conservative global-null alert envelope using the first fixed holdout gate

**Source-supported prospective result, not calibrated or adopted.** Applies
only to one completed target attempt in the two blind periodic campaigns
(NO_RECORDED_EVENTS, KNOWN_HOST_RESIDUALS), when the entire target is under
the statistical global null. It is not a per-signal FAP on a real known
planet host, an astrophysical FPP/NFPP, a maximum-based terminal FAP, or a
substitute for the frozen calibration protocol. No changes to the engine,
thresholds, current CI candidate, protected populations, or data sources.

## Exact deterministic containment

The exact research revision inspected is 2cbb88f3a6a08db8a75e2c5cd4748cb9f82f8c7f.
Runner blob 782acc652630e30dba6fc6b77fc88167db0c5cfb, residual policy
3092c48b66071a314d7f2709732da6948956d6e4, core policy
e133e5e7ffbc73472ee846c29c455804723a16be. Their SHA-256 pins and line
numbers are in RESULT.json, with source checks in verify.py.

In HunterSurveyRunner.classify:
* The candidate list starts empty (line 802), pass starts at 1 (866).
  Standard A BLS is executed at 1644, using A flux; the admitted B
  span limits the search domain (882). The A gate must qualify (2003).
  The promoted ephemeris comes from the standard A fit (2018).
* If fixed-B repeat fails (2112), numerical failure is non-null.
  The actual blind branch sets canContinue to failure==null
  (2151–2153); if false, the function returns before candidate append
  and residual continuation (2255–2306). There is precisely one
  append to the candidate list at 2381, guarded by failure==null.
  Diagnostic alternatives are not appended. Later passes can only
  happen after the original local gate succeeds and mask/retention
  conditions allow continuation. The blind mask uses local A
  ephemeris (2463 onward), not B flux to select timing.
* Worker pre-history eligible count derives from result.rows (2812);
  the eventual history/notification route filters that list (2967,
  3109), it cannot create a candidate missed by classify.

Define F to mean at least one pre-history eligible alert anywhere
in that blind periodic attempt, and R1 to mean the first A-nominated
standard candidate qualifies and the original first fixed-B repeat gate
passes. Then for this scoped fixed policy:

    F subset R1, so P_H0(F) <= P_H0(R1).

Proof: if no first candidate qualifies, execution returns no rows.
If a first candidate fails the B repeat gate, failure is non-null;
blind canContinue is false and execution returns the still empty list.
Therefore any later or first eligible alert implies the first B repeat
gate already passed. This is an event containment, not an independence
assumption, and is unaffected by number of later searches, morphology,
spatial reviews, or residual stops. It is not an equality. The source
proof is direct; the 4,096 enumerated logical paths are only a finite
sanity check. Existing public receipts corroborate the two blind stopped
paths: one discovery-gate stop and one B control alert despite 7/7 event
support. INDEX_ROSTER receipt is retained separately and is excluded.

INDEX_ROSTER is not covered: earlier trusted catalogue masks can permit
continuation despite a failed first B gate. Also, global-null false-alert
control does not bound false *additional* candidates on a real host
where the first signal is genuine; repeated campaigns/plans across
one target are outside this single-attempt statement. Mono search is
separate. No inference is made from the two observed non-alerts.

## Why this may shorten prospective research

If a future independent null experiment under a locked policy supplies
a valid upper confidence bound for **R1** itself below 1%, that same
bound is a conservative upper bound for the full attempted alert event
under the restricted global null, regardless of subsequent adaptive
searches. In that case the costly later residual/comparison computations
are unnecessary for demonstrating this particular **alert-rate upper
bound** (not for measuring sensitivity, per-signal FAP, full-family
maxima, or assessing mixed real-planet systems).

One may also bound P_H0(R1) through a statistically valid conditional
fixed-ephemeris holdout test, given the A-derived parameters and the
admitted B observation design; A search multiplicity alone does not
invalidate a *truly* conditionally valid B test. This conditional validity
is unproven: selecting the admitted B geometry, stellar common noise,
instrumental correlations, and the engine's first B fixed-phase
coverage/controls must all be represented in the null law. The empirical
phase controls have not been established as exact invariant
randomization groups or calibrated p-values. No alpha allocation or
probability is activated here.

This is a restricted alternative to repeated expensive full-family
evaluations for one upper-bound estimand, **not an authorization to
replace the original scientific endpoint**. The previously audited
reference data are not matching complete independent null trials and
must not be treated as such. Controls, model validity, independent locked
evaluation, 97.5% confidence and sensitivity at matched FAR still have
to be demonstrated before any such upper bound can be advertised.
The proposed route avoids overclaiming; retain the frozen protocol and
report any desired change for explicit approval.

Reproduction: execute verify.py with exact checked-out runner, residual
policy, core policy, and the three already retained public terminal
receipts (the result records their original SHA digests). No private
target list or new FITS is consulted. This is a source/trace audit and
a mathematical containment argument, not a fresh Android experiment.
