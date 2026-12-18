# FAP calibration protocol — not yet calibrated

The legacy 19/12000 and 1/1200 counts are invalid (see README.md). Corrected sign controls retain astrophysical signals and are stress tests only.

## Frozen endpoint and population
Before inspecting calibration outcomes, freeze the production commit, target selection, cadence/sector selection, quality filtering, detrending, search grid, harmonic selection, residual passes and stopping rules. Record the maximum search statistic over every eligible trial for each target, including all sectors and passes; record negative searches and invalid products separately. A censored SDE of zero is not a raw maximum statistic. Instrument the production search to retain uncensored maxima before applying gates.

Select a separate held-out population of real observations with independently documented absence of known transit/eclipsing signals; absence from catalogs alone is insufficient. Model stellar variability and instrumental correlations, preserve timestamps, gaps and uncertainties. Compare null residual autocorrelation, variance by timescale, tails and sector dependence against held-out observations. Reject a null model that fails these diagnostics. Fit any signal-removal or noise model without using the candidate's tested statistic to tune thresholds. Document model uncertainty and limitations.

## Conditional Monte Carlo inference
For an observed maximum T and B exchangeable null maxima, use (1 + number of null maxima >= T)/(B+1), counting ties conservatively. This is a conditional Monte Carlo p-value only when exchangeability under the stated null is justified. Simulations from a fitted model generally require additional validation; the rank formula alone does not establish calibration. Missing trials invalidate the planned ensemble; never silently drop them. For resolution 0.001 use at least 999 valid replicates per target; resolution is not precision. Report Monte Carlo uncertainty separately and account for dependence across repeated observations and targets.

Validate calibration on untouched null targets at prespecified levels 0.01 and 0.05, reporting target-level uncertainty and failures. Evaluate sensitivity separately on injected transits and known planets. For survey-wide claims account for the number of targets and dependence, e.g. Holm adjustment of valid target-level p-values. Astrophysical false positives require independent vetting; FAP is not planet probability.

## Release gate
Until the above evidence exists, expose no calibrated FAP in production. Keep existing SDE/SNR thresholds unchanged. Do not treat sign inversion, block-sign transformations or catalog FP events as clean noise-only nulls. This protocol is a prospective specification, not an executed calibration.

## Observed control archive, 18 December 2026

Download the unreviewed-control-candidates artifact from [run 50363973322](https://github.com/Xilonalpha/farafals/actions/runs/50363973322) and extract to a fresh directory. From the repository root run

```sh
python3 repair_audit/residual_replay/audit_cohort.py /path/to/extracted-directory
python3 -m unittest discover -s repair_audit/residual_replay
```

Python 3.11+ verifies FITS digests against the supplied manifest, checks filename identities and the archived production Kotlin trace, and recomputes diagnostics from the exported residuals. The hashes verify internal consistency. Independent authentication requires reacquisition from MAST.

The 20 distinct TICs had no TIC overlap with replay.tsv or either observed JSONL benchmark. The archive contained 64,047 grouped samples and 22 search passes, including two follow-up passes. Two primary passes had SIGNIFICANT_TRANSIT status. The observations have no independently reviewed negative labels. A detection may reflect a real signal. Neither the 22 passes nor the 64,047 samples constitute independent targets.

Splitting at gaps longer than 1.5 median sampling intervals yielded 2–142 segments per product. Within-segment lag-one correlations ranged from −0.03267 to 0.28783. Fractions beyond three robust scales from the median ranged from 0.171% to 2.652% (scale = 1.4826 MAD). These ranges describe heterogeneity, without a common Gaussian or exchangeable noise assumption. No individual or survey FAP is estimated. Even if all 20 were exchangeable null targets, one rank comparison against that ensemble would have minimum plus-one rank 1/21. Repeating dependent searches cannot supply the missing independent evidence.

## Held-out evidence gate and six fresh MAST downloads

The executable `heldout_fap_gate.py` checks disjoint TIC identities and one complete uncensored search maximum per target, with ties counted as exceedances. Under externally justified exchangeability and independent held-out targets (conditional on the fixed calibration population), it tests levels 1% and 5%. The illustrative prospective acceptance tolerance is at most 50% inflation above each nominal level. The two one-sided exact Clopper–Pearson upper limits use 2.5% error each (nominal simultaneous confidence at least 95%). Even with zero validation exceedances, at least 245 independent validation targets are needed at 1%, and 48 at 5%; nonzero exceedances can require substantially more. A separately sized reference of 999 controls is necessary for 0.001 rank resolution, not sufficient for a reliable estimate at that tail. The screen does not prove that the null model is appropriate, that sectors are independent, or that its thresholds are suitable for any survey. It never writes a calibrated FAP. The included Holm calculation needs valid marginal p-values and a predeclared family; it controls familywise error, not the numerical probability of any alarm in a particular survey.

The pinned six products are an exploratory replay, not an independent null set. The four unreviewed sources are the four smallest unexcluded TICs in the preset quiet-star preselection, using the earliest product in the repository index for each. They can overlap the earlier 20 candidates and must not be added as independent evidence. The other two are SHA-pinned known-planet detection controls. The trace extracts Kotlin code from the production FITS parser, detrending, BLS and residual passes. It verifies FITS header identities, logs uncensored maxima even for non-detections, and distinguishes significant intermediate pass outputs from peaks actually retained after duplicate rejection. The time-domain summaries use grouped residuals, not independent samples. The nearest-integer alias check is descriptive only and does not establish an astrophysical link. This scope is one 2-minute SPOC light curve per target, not a calibration of interactive sector selection or live survey actions.

```sh
export FAP_RESIDUAL_DIAGNOSTICS=1
python3 repair_audit/residual_replay/run.py /path/to/clean/fits --download \
  --fap-trace --trace-manifest repair_audit/residual_replay/heldout_observed_products.json
python3 repair_audit/residual_replay/heldout_observed_summary.py /path/to/clean/fits > summary.json
diff -u repair_audit/residual_replay/heldout_observed_summary.json summary.json
diff -u repair_audit/residual_replay/heldout_observed_trace.tsv /path/to/clean/fits/faptrace.tsv
python3 -m unittest discover -s repair_audit/residual_replay
```

The [NASA TESS FITS specification and documentation](https://heasarc.gsfc.nasa.gov/docs/tess/documentation.html) and [MAST product overview](https://outerspace.stsci.edu/spaces/TESS/pages/14563420/2.0%2B-%2BData%2BProduct%2BOverview) identify SPOC provenance and quality information. [ESA CHEOPS](https://www.esa.int/Science_Exploration/Space_Science/Cheops/How_to_characterise_an_exoplanet) is a different instrument, primarily for follow-up; its photometric precision is not a TESS noise estimate. For transit scores and colored noise see [Kovács et al.](https://doi.org/10.1051/0004-6361:20020802), [Pont et al.](https://doi.org/10.1111/j.1365-2966.2006.11012.x), [Twicken et al., Kepler Data Validation I](https://doi.org/10.1088/1538-3873/aab694), and [Kunimoto et al.](https://doi.org/10.3847/2515-5172/acb149). Their measured quantities and pipeline-specific calibrations cannot be reused as SINTESYS FAPs.

Local replay with Kotlin 2.0.21 and OpenJDK 21.0.13.1 on source `a22f27cb57ad05f0ca876feb544d70d8445a8587` (TESS engine SHA-256 `0a5421325b00b207dbb2d5824a67ad016689c32b83b89cb14d0a4ae04cf6a47b`): 82,478 accepted cadences before grouping, 19,592 grouped samples and 11 executed trials. All six FITS headers matched the intended TIC and sector. The two positive controls yielded 4.612370 d and 2.148645 d. For the unreviewed sources, two primary searches were significant under the unchanged BLS threshold; one returned a single-event flag and one no significant transit. Within-segment lag-one correlations among those four were 0.07373–0.28783; fractions beyond three robust sigma were 0.347%–2.652%. In the positive controls, repeated exact ephemerides were logged yet excluded from the residual results. One KELT-19 A b near-period peak was retained by the existing rule (ratio 1.00103; drift 0.00542 cycles over the first-pass baseline); it is an alias/remaining signal to review, not another planet. Zero independently adjudicated null TICs were used; no individual or survey FAP is estimated.

The report/UI changes keep the state unavailable. The agency text removes its Gaussian proxy from both probability output and review gating. A threshold-based provisional review uses the existing SNR and data-coverage conditions, not calibrated evidence. This change does not revise the Kotlin FITS/BLS detection threshold.

## Frozen production calibration bundle (final closure lot)

No qualifying independent target labels were located. The [TESS TOI catalog paper](https://doi.org/10.3847/1538-4365/abefe1) describes vetting of detected events, not a representative cohort of transit-free light curves. Its false-positive dispositions may be real astrophysical eclipses. [Mullally et al.'s standard-star study](https://doi.org/10.3847/1538-3881/ac4bce) gives sensitivity-limited variability constraints, not ground-truth, representative nulls. The [Kepler DR25 study](https://doi.org/10.3847/1538-4365/aab4f9) treats inversion/scrambling as matched-pipeline false-alarm surrogates, with known differences from observed event populations; the results cannot calibrate TESS/SINTESYS. The recent [TESS controlled-injection and BLS study](https://doi.org/10.3390/galaxies14060114) likewise distinguishes its synthetic null-surrogate rate from real-world false-positive probability and does not provide our independent null cohort. These searches do not establish nonexistence of a future qualifying set. No researcher was contacted.

The new offline verifier rejects missing, overlapping or reused TICs, missing independent review files, altered FITS/trace bytes and mismatched production pipeline pins. It collapses all predeclared sectors and all adaptive passes into **one maximum per target**, so multiple products and passes cannot inflate nominal sample size. Only one target per declared independent acquisition/analysis block is admitted across both splits. This is a conservative structural restriction, **not** proof of independence. Common calibration, sector or instrumental effects can still invalidate the binomial model. The same frozen search, acquisition and applicability specification must cover controls and deployment. This verifier does not support a different number or routing of user-triggered searches without a new predeclared design.

Preregister the UTF-8 plan, externally anchor its bytes and timestamp **before scores are available**, and retain a review record per target under `review_dir/<TIC>.json`. Supply `schema: "tess-fap-cohort-v1"`, `endpoint: "max_uncensored_sde"` (or `"max_signal_residue"`), `engine_sha256`, `harness_sha256` and `runner_sha256` for the TESS engine, `FapTrace.kt.in` and `run.py`. Include `preregistration_reference`, `population_reference`, `dependence_reference` and `review_protocol_reference`. Each element of `targets` must specify integer `tic_id`, `split` (`calibration` or `validation`), unique `independent_block`, `review_status: "NO_KNOWN_TRANSIT_OR_ECLIPSE_AFTER_INDEPENDENT_REVIEW"`, `review_reference`, `review_record_sha256`, and `products` (array of SPOC `file` / `sha256` pairs, one per expected sector). The reviewer must be independent of calibration results and must record what limitations prevent adjudication, including undetected signals; a catalog-only match/absence does not suffice.

```sh
python3 repair_audit/residual_replay/run.py fits_dir --download --fap-trace \
  --preregistered-plan plan.json --plan-sha256 "$FROZEN_PLAN_SHA"
# Externally anchor the production run receipt before validation reporting.
python3 repair_audit/residual_replay/fap_cohort_bundle.py plan.json "$FROZEN_PLAN_SHA" \
  fits_dir/fap-receipt.json "$PINNED_RECEIPT_SHA" fits_dir/faptrace.tsv fits_dir review_dir
```

The runner only writes a completion receipt after its Kotlin subprocess and trace coverage checks pass. The verifier requires the independently pinned receipt and the matching raw files. Hashes check consistency, not authenticity or the timeline: do not self-issue reviews, infer review from a digest, or treat a receipt as proof of sampling assumptions. Stopping rules and scope are pinned with the Kotlin implementation. Human review still must assess label validity, track dependence, and demonstrate predictive calibration. Use a separate untouched confirmatory batch after altering any design parameter.

The [NIST exact binomial reference](https://www.itl.nist.gov/div898/software/dataplot/refman2/auxillar/exacbino.htm) supports the one-sided bound. The previous 245 figure is the mathematical zero-rejection minimum, **not** an adequate 1% design on its own. Under the conditional IID Bernoulli assumption with actual Type I rate equal to 1%, the prospective 1.5×-ceiling test has only 8.52% power at 245 targets and 21.89% at 1,000. At 5,000 it has 88.48%, with at most 58 observed rejections. For nominal 5%, 1,000 validation targets give 88.94% prospective power. These are design calculations, cross-checked against SciPy's independently implemented Beta quantile/binomial CDF, not measurements or guarantees of simultaneous power. The calibrated rank reference must be separately sized. Both probability outputs remain unavailable without qualifying evidence; a Holm-adjusted p-value is not a measured probability of any alarm in the survey.
