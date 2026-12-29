# Can external detections establish the null fraction without individual null certification?

**Decision: the existing reference records cannot establish it; no protocol change.** This is a quantitative feasibility audit, not FAP/FPP/NFPP. No source identities from the private reference are exported, no protected data and no new photometry.

## Conditional identification

Let F indicate a true physical non-null target (at least one relevant astrophysical signal), and D indicate an external search detection. On a common, outcome-blind independently sampled target population, if external sensitivity P(D=1|F=1) is bounded below by s_L>0, then P(D=1)>=s_L P(F=1), irrespective of external false positives. Hence null prevalence f=P(F=0)>=max(0,1-r_D/s_L). In particular, reusing an external negative selection as if its observed detection rate were independently sampled is not valid. Unknown external outcomes must be conservatively treated as detections when bounding the detection rate. The actual sensitivity lower bound has to concern the same physical non-null class, cadence, observing masks, population and pipeline, not the recovery of previously selected detected objects.

Combine this with q<=U_H/f from the preceding research commit f0148efe. Allocate alpha=0.025/3 to the upper Hunter rate U_H, upper external rate U_D and lower external sensitivity s_L, ensuring joint confidence at least 97.5% by the union bound. Under iid independent mixed samples and a prespecified terminal threshold, q<=0.01 requires:

    f >= U_H / 0.01
    s_L >= U_D / (1 - U_H / 0.01)

If the last denominator is nonpositive, or the required sensitivity exceeds 1, that design cannot establish the one-percent FAP upper bound even at perfect external sensitivity. The calculations below deliberately grant independent iid outcomes hypothetically, something not demonstrated in the real cohort.

## Verified archival coverage

The prior authorized private **reference-only** archive SINTESYS-reference-SPOC-product-audit-v2.zip (SHA-256 in PLAN.json) was read locally, checking all 43 manifest entries and exact 10,000 unique target records; 22 scoped replays were incomplete. All 10,000 have unverified exact TPS current product SHA, processing/mask identity and sensitivity, and are not certified nulls. Seven targets contain a documented historical TCE in at least one release. Conflicted non-detections are not negative evidence even if some other release reports no TCE.

For the conditional design example, pessimistically count the 22 incomplete Hunter records as events and all missing or conflicted external records as detections. If the remaining records had really been independent complete terminal nonexceedances, U_H=0.360094%, requiring null fraction >=36.0094%. This is NOT a measured Hunter alarm rate; the prior records are scoped replay observations, not the whole-family terminal outcomes.

| External negative evidence level | Reported negatives | Historical TCE conflict | Pessimistic positives/unknowns | Required external sensitivity lower | Feasible even at s_L=1? |
|---|---:|---:|---:|---:|---|
| Both selected sectors, historical | 7,919 | 6 | 2,087 | 34.1611% | Conditionally yes |
| Exact effective pair mask | 2,016 | 0 | 7,984 | 126.2573% | No |
| Exact nominal pair | 418 | 0 | 9,582 | 150.4672% | No |
| Exact current input byte identity | 0 | 0 | 10,000 | 156.2729% | No |

The first line cannot be used: historical masks/product versions are not exact and s_L is not established. Even perfect external sensitivity is insufficient for the more exact archival strata under this pessimistic missingness design. This is a concrete quantitative limit of the available registry, not a demand to rerun all observations.

For a new independent, outcome-blind cohort with 880 units and zero complete terminal/external detections (hypothetical geometric upper bound only), the three-way confidence allocation requires null fraction >=54.2556% and external sensitivity lower >=1.18606%. At 233 units the Hunter bound alone exceeds 1%. A promising numeric design is therefore possible only after actual independence, external coverage, and a valid sensitivity lower bound are demonstrated. The 880 geometric cap is NOT a roster of certified units. The original 10,000 protocol is untouched.

## Scientific transport obstacle

NASA/TM-2018-220190 documents Sector 1 TPS minimum orbital period 0.2 d, 0.5–15 h trial pulse durations and minimum two transits (https://ntrs.nasa.gov/api/citations/20190002535/downloads/20190002535.pdf, §4.2). Guerrero et al. explicitly discuss that TPS/QLP were not designed to search for single transits (https://doi.org/10.3847/1538-4365/abefe1). Current Hunter actual source app/src/main/java/com/synthesis/service/worker/HunterSurveyRunner.kt at frozen research commit f0148efeb9cf29156e2bde9c0cfc773500d3635f, blob 782acc652630e30dba6fc6b77fc88167db0c5cfb, lines 2530–2551, records the single-dip screen as a distinct non-confirmed event with no period or local FAP. Thus official TPS cannot furnish a guaranteed strictly positive external sensitivity floor for the whole Hunter family, including possible single dips or signals with insufficient coverage. Recovery of known TOIs or mean planet injection recovery is not a universal floor for weak, eclipsing, contaminated and other astrophysical signals, especially conditional on being previously undetected. Distinct cadence and incomplete masks also prevent transfer.

Kostov et al. TESS Ten Thousand (https://doi.org/10.3847/1538-4365/ade2d8, VizieR J/ApJS/279/50) reports 10,001 validated binaries and table 2 with 872,720 unvetted eclipse-like sources. This is a selected positive catalog, not an outcome-blind denominator or a proof of absence. Full public metadata requests only (CDS ReadMe 404, ASU table3 404, TAP table3 503) were unsuccessful; no private TICs submitted and no inferred zero match. Further equivalent requests are not justified by this bottleneck. A published detection catalog cannot supply s_L without independent complete sensitivity evidence covering all relevant physical classes.

## Reproducibility and next gate

All counts are reproducible from the previously authorized pinned reference archive with audit.py; output contains only aggregates. Binomial CDF verifies the independent beta quantile inversion, and rerun is byte-identical. To actually pursue the alternative, first establish a prospectively sampled batch with verified independence and full terminal outcomes, plus an external detection process with independently demonstrated positive sensitivity over the same prespecified non-null population; a distinct mono-screen confidence allocation would require prospective approval and cannot silently omit this family. Without these, keep FAP/FPP/NFPP unavailable. No alteration to production, main, thresholds, or protected populations.
