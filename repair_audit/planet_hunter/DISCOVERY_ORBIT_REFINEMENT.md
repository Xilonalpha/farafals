# Discovery-only orbital refinement (offline diagnostic; never emits an alert)

The replay fits only the earlier native-cadence PDCSAP sector of each checksum-locked product pair. Sector identity, TIC, cadence and chronological disjointness are verified. No published period or epoch is supplied to BLS, local refinement, or the later-sector checks. This is a known-target benchmark: the preset search bands and the selection of hosts are not blind target selection. Multiple cadence products of a sector do not constitute independent observations.

Import the production FITS parser, detrending, BLS, and held-out validator. Compare the original BLS ephemeris and a frozen refined ephemeris using the **same discovery BLS duration and depth**, production controls (0.25/0.50/0.75 phase), and a separately recorded 0.125-phase challenge. The alternative phase challenge is a leakage/noise diagnostic on the same samples; it is not an independent null trial or an empirical FAP. Only an observed timestamp, never a later-sector flux value, is needed to propagate uncertainty. Never expand, slide, or optimize the holdout windows after looking at their flux.

## Refinement and covariance

Center the reference seed at the nearest discovery cycle to the time midpoint. Fix integer cycle labels and the BLS full duration. Use a symmetric trapezoid with each ingress/egress 20% of duration, averaged analytically over an ideal rectangular exposure of width TIMEDEL. This is a timing approximation, not a physical planet radius/limb-darkening fit. Kipping (2010), [doi:10.1111/j.1365-2966.2010.17242.x](https://doi.org/10.1111/j.1365-2966.2010.17242.x) motivates evaluating the exposure average; the exact TESS shutter/coadd window need not be rectangular. The engine's detrending and retained flux uncertainties are unchanged.

For each (epoch, period) trial, the weighted χ² analytically profiles one constant normalization and one nonnegative depth using inverse variances. Fixed temporal rows are chosen before the local fit, and reused for all trials. Search only ±0.375 duration in epoch and ±0.75 duration in endpoint drift, with at most 5 × 81 scores. Return no covariance when a bound is reached, duration is insufficiently sampled, the local data requirements fail, or the Hessian is ill-conditioned. This is a local optimizer: it does not detect aliases or cycle slips. A low-SDE or insufficiently supported seed remains insufficient irrespective of the diagnostic result.

For the conditional Gaussian quadratic approximation, C = 2H⁻¹ × max(1, χ²/(N−4)), transformed from scaled search coordinates into days. For cycle n, Var(t(n)) = C₀₀+2nC₀₁+n²C₁₁. Report C₀₁ explicitly. This is local curvature, **not** calibrated predictive coverage: photometric correlation, TTV, duration/template mismatch, alternative basins, and extrapolation are not covered by the inflation factor or code. In particular a timing uncertainty of order the full transit duration warrants abstention, not a larger holdout window. See [NASA Exoplanet Archive: linear transit ephemerides](https://exoplanetarchive.ipac.caltech.edu/docs/transit_algorithms.html) and [Price & Rogers: finite exposure and covariance](https://arxiv.org/abs/1408.4124).

## Reproduce

From repository root, `python3 repair_audit/planet_hunter/replay-orbit-refinement.py /tmp/orbit-fits` requires Java and Kotlin 2.2.21. Files are fetched exclusively from STScI MAST, then verified with `orbit-refinement-products.tsv` (which also locks the sector pairing, cadence and bands); `--tic` can be repeated to restrict the replay. The code extracted for the JVM is the same parser, BLS and independent-sector validator used by the app. No Android execution, production integration, new detection, or FAP is claimed.

## Independently held-out native-cadence observations

The fixed 16,384-point grid is part of this engineering benchmark, not a
production truncation. For LHS 3844 b S101→S102 at native 20 s, the finer
discovery grid already gave 46/46 in the held-out sector, with no phase-control
hits and zero supported events in the separate eighth-phase challenge (0/45).
The refined ephemeris independently retained 46/46; it **did not cause** an
improvement over this finer-grid seed. Its conditional midpoint scale is
0.90 min. The preceding 41/46 case used a different, coarser discovery grid.
Native 120 s stayed 45/46 in this frozen setup. Pi Mensae c native 20 s did
not produce a usable seed on the locked ordinary-band run; the 120 s refiner
abstained rather than optimizing on B. No archive ephemeris entered the fit.

Across the shortest periods, TOI‑6255 b remained 0/115 after refinement;
about 77.14 min conditional midpoint scale is larger than its fitted
18.76 min event length. GJ 367 b remained a control alert. These are negative
validation results, not cases to promote by widening a held-out window.
