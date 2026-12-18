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
