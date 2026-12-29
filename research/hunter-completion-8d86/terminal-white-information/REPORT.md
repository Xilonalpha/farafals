# A-only conditional white information: common physical units, not common null law

The 140 routes in the actual worker ledger were previously stored with
heterogeneous raw A coordinates: BLS signal residue, native Astropy-based
likelihood, and coherent gain. The exact original FITS from all three
already examined public regressions were recovered from existing preserved
artifacts, with no new astronomical-provider query. The two-target plan
was evaluated first (99 routes); the only missing existing public
regression was then recovered from artifact 18068758099 (SHA
ddcd6f75f05e114c78991cdb1cd545d1cda28064e8357da5635b3adeed32c322).
The extension did not select targets by score; all 99 original result
rows were identical in the expanded run.

For a fixed two-level box with independent white errors, weights
w_i=1/sigma_i^2, total inverse variance W, in/out subsets I,O, subset
weights W_I,W_O, and weighted mean difference d=mean_O-mean_I, the
profiled improvement over a common constant satisfies

    Q = delta chi^2 = d^2 * W_I * W_O / W.
    Var_conditional(d) = 1/W_I + 1/W_O.
    Q = (d / sigma_d)^2.

For the exact Kotlin weighted BLS implementation this is also
W * SR^2, as follows by substituting its weighted centered bin sum.
The recent source preweights centered flux once before the grid loop.
The native archived Astropy-based raw likelihood is 0.5*W_I*d^2, so
2*raw_likelihood is not precisely Q unless the outside baseline has
effectively infinite information relative to the inside. The native
conditional depth error and SNR record both levels. The native
reconciliation derives W_I from the archived likelihood and depth,
then checks the reported error against the actual total weight from FITS.
It does not reoptimize any clock. The coherent search fits separate
constants to its two A segments with a shared depth; its reported gain
already has delta chi-square units, but is a different baseline model
and is retained under a separate lane.

Sources: [Kovács, Zucker & Mazeh (2002)](https://arxiv.org/abs/astro-ph/0206099),
[Astropy BLS v8.0.3](https://docs.astropy.org/en/stable/timeseries/bls.html),
and [Burke et al. 2006 Appendix](https://arxiv.org/abs/astro-ph/0512207).
Exact implementation references at research parent 1b8ab7ce:
TessFitsLightCurveEngine.kt blob 7403bc6cae8852bc49d16bf1916efda4d65c45be,
lines 1728–1765, 1820–1888; HunterCoherentShadow.kt blob
759f89bee9451089703100b3d9fcf0b3b3995443, lines 247–272.
Prior preserved native reference implements the exact likelihood, depth
error and SNR conventions.

## Actual data and checks

Four exact A prepared input digests matched the archived native status
receipts: 14,833 native rows (15363900), 3,272 and 3,084 grouped rows
(231717326 pass 1 and residual pass 2), 30,304 native rows (TOI-270).
The pass 2 mask is the already recorded A-only ephemeris. A total weight
was never estimated from B. Original FITS identity, hashes, TIME system,
cadence, admitted row counts and exact prepared digest all checked.

- **90/90** Kotlin fixed-clock scores: exact original phase bin membership
  reconstructed, independent weighted two-level and null residual fits.
  Maximum relative difference from W*SR^2: 5.56e-15; maximum absolute
  direct residual-difference discrepancy: 1.82e-11.
- **48/48** native selected ranks: actual archived d/error/SNR, likelihood
  and whole-pass W agree with the two-level algebra within 4.22e-16
  relative. Twice the native raw likelihood exceeds the two-level gain
  by a factor 1.001923–1.070265 (0.1923%–7.0265%); 7 strict pair-order
  reversals across the four native within-pass rosters, no highest-rank
  reversal. This is a material score-convention distinction, not a bug
  in the published choice of objective and not permission to rerank.
- **2/2** coherent direct routes retained with their separate-baseline
  conditional gain, not independently refit here.
- Independent Kotlin/JVM 2.0.21, target 17 normalization verifies 140/140
  output values (max relative difference 0.0), 6 invalid input cases
  rejected. The actual original Kotlin BLS source remains unchanged.

All 140 rows are actual previously visited routes, not independent
trials. This gives a common dimensionless conditional white-gain scale
for the two-level fits, but different model families, phase grids,
selection rules, detrending, covariance, and residual/adaptive stopping
still produce different null sampling laws. Even that conditional gain
must not be treated as a calibrated probability or chi-square tail
without a valid noise model and the complete search correction. The
coherent separate-baseline model is explicitly kept distinct. No
promotion threshold or detector is modified, and no scientific
whole-family endpoint is declared complete. FAP/FPP/NFPP are unavailable.

Full data are retained in compact JSON, input TSV, and exact scripts.
Two expanded Python runs are byte-identical. Prior two-target result is
reproducible using the included original script and local original
artifacts, and is verified by its exact SHA. Raw FITS are not duplicated
in the repository. No protected population or production branch accessed.
