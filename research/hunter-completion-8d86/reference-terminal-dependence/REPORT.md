# Observed detector dependence of archived Hunter score precursors

The actual authorized 10,000-reference checkpoint is reused, not a new
cohort or a synthetic test. Verified archive SHA and the original
reference-only geometry SHA are in PLAN.json. Read only the original
REFERENCE-QUEUE and the 836 authorized replay directories' A-frozen,
B-fixed, A-seal and PRODUCTS files, verifying their manifest hashes.
Exact A seal SHA, all 9,978 scoped A/B TIC joins and original FITS
filename, SHA, byte count, sector and detector linkage verified.
One additional product pair had no scoped A/B replay; 22 roster units
lack a complete scoped replay, not negative results. No protected
identity, photometry, result, provider call or new data selection.

The descriptive pair covariance is computed after subtracting the mean
within each sector, for distinct unordered observations in the same
detector or the same sector but different detector. The symmetric
correlation denominator is the mean of the two squared residuals in
each pair. The group-sum formula is checked by explicit NumPy enumeration
of every pair. No independent-pair hypothesis, p-value, confidence
interval or null certification is asserted. For the sparse Boolean
flags, the expected same-detector count under hypothetical exchangeable
placement within each sector conditional on its observed total positives
is computed exactly as a rational number; this is a descriptive
comparison, not a validated randomization distribution.

| Archived precursor | available | same-detector centered pair correlation | same-sector different detector |
|---|---:|---:|---:|
| A uncensored SDE | 9,978 | +0.0216859 | -0.0064085 |
| B blind SDE | 9,978 | +0.0059235 | -0.0038462 |
| B fixed weighted contrast | 2,770 | -0.0090728 | -0.0047665 |

The fixed-B contrast is missing for 7,208 (the recorded selected
conditional fit/coverage process); not imputed. Its correlation is
therefore not comparable to the complete SDE populations. Centering
within a finite sector introduces negative cross-pair products even
without physical negative dependence. Differences are descriptive, not
evidence of causal detector correlation.

38 A-qualifying targets give 11 same-detector positive pairs, versus
8.2669848 expected under the hypothetical placement given the actual
sizes and sector totals. Nine B-repeat flags give zero same-detector
positive pairs versus 0.7342064 expected. No A-qualify/B-repeat joint
positive, no numeric promotion among the 9,978. A constant endpoint
has no estimable correlation; sparse precursor positives cannot
certify independence of extreme full-family scores. None of the
2,069,227 same-sector pairs is counted as an independent experiment.
The observed array neither establishes a detector-independence law
nor supports declaring 10,000 independent noise controls.
 
This is empirical dependence evidence at the score/gate level and
distinct from the earlier geometric graph and raw-flux correlations.
Result reproduced byte-for-byte; explicit enumeration matches the
aggregate products and pair counts. It does not show detection
sensitivity, certify nulls, or calibrate FAP/FPP/NFPP. No thresholds,
population, production or APK changes.
