# Fixed-B failure attribution on the authorized historical reference sample

**Development evidence only.** The previous scoped first-gate cross-tab established zero joint A-qualification/fixed-B-repeat successes among 9,978 complete historical pairs. This follow-up isolates the 38 A-qualified rows using the frozen question in PLAN.json. It reuses the already pinned reference-only parser prefix, 836 A seals, 3,344 manifest-checked files and 19,956 exact product joins. The 22 incomplete records are still unknown. No new observations, protected data, model fits, thresholds, or source identifiers were used.

## Exact attribution

| Original first failure | Count |
|---|---:|
| A morphology/eclipse warning | 18 |
| B control alert | 6 |
| B not recovered | 8 |
| B partial support | 6 |

Separately, fixed B status across the 38 rows is CONTROL_ALERT 19, NOT_RECOVERED 11, PARTIAL 8. All 38 had control coverage, 37 had at least three covered events, 19 encountered control hits, 20 had zero supported events, 18 at least one. None passed the original repeat conjunction. Exactly one had positive full support but a control hit, which is not a rescued signal. The historical order of first failures must not be conflated with independently adjudicated binary truth: the A warning is a caution, not proof of an eclipsing binary.

The current Kotlin `predictSector` derives PARTIAL when `0 < supported < covered` with covered controls and no control hits; `PlanetHunterPolicy.repeatPass` additionally requires REPEATED, covered >= 3, equal supported/covered, control coverage, zero hits. Removing only its literal equality while retaining status would change zero rows in this historical subset. Changing the status would be another scientific policy change. Eight rows meet the *necessary*, not sufficient, conditions for a partial-support-only re-investigation after excluding control failures and inadequate event count, two of which first have an A warning. Only six have B_PARTIAL as their first failure.

These six show positive signed fixed-B depths and weighted contrasts in all six, with median contrast 11.3932753353 (range 1.8241622719–22.9258833844), and median fitted depth 4,140.9074 ppm (range 47.1913–85,797.8160 ppm). But they have only 24 supported of 169 covered events in aggregate. Thus this is **not** a set of nearly complete recovered transits. Five separately executed blind B-only searches qualify by their own B detection criteria, but that is not validation of the A ephemeris; their period-ratio range is 0.41777–1.20054, so the two searches need not agree. Zero of six pass the archived masked-repeat or split diagnostics. The signed contrasts are not calibrated Gaussian z-values, and the sample is selected on A outcomes. These results neither designate planets nor verify nulls.

## Consequence for the research path

The all-covered requirement is not the sole bottleneck: 32/38 are already stopped by an A warning, control hit or no recovered B events in the historical first-failure ordering. Six merit investigation only under an independently calibrated cumulative fixed-ephemeris statistic. Their present evidence cannot justify replacing the repeat gate, even though several are positive by a cumulative diagnostic. The original source candidate and the frozen 97.5% criterion remain unchanged. No FAP, FPP, NFPP, completeness estimate, or equal-FAR improvement is established; this reference frame is not an independent null population. Do not select these six as a validation set or acquire their original observations without eligibility clearance.

## Reproduction

`ablate.py` with the original pinned `audit_reference_scores.py`, reference-only directory and manifest-pinned cumulative reference archive; FINAL_RESULT.json reproduced byte-identically on a separate invocation. Source and inputs are verified using SHA-256, with no protected photometry accessed. The source scope and policy lines were independently established in the previous first-holdout-containment report (commit 974a768). No original evidence overwritten.
