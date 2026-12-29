# Same-route numerical terminal-family frontier

The complete previously conserved observed A/B vector from e80286a is
the sole input (three public worker regressions, 140 route instances,
420 route-model instances). No re-fitting, target selection, observing
data retrieval or protected population access takes place.

A potential implementation error in a future terminal rank is to take
the largest detection score in A and independently take the largest
validation score in B, even when they refer to different orbital clocks.
This can form an unattained vector, effectively validating an event
with evidence from another event. Merely storing separate scalar
maxima is not sufficient.

We keep all observations and partition them by the exact target, B
FITS receipt, declared A score-unit lane, route lane, adaptive pass,
B reference-score scope and fixed model identity. A fully estimable
route contributes a six-coordinate vector of its own A score, B
primary signed z and four primary-minus-control contrast z values.
These are raw, dimensionless/weighting-specific numerical quantities
in their existing declared domains, not calibrated p-values.
No comparisons are made across the declared families, no new
common scaling or thresholds are fitted, and no scientific
discriminators are removed.

For vectors x,y in a fixed numerical family, x strictly dominates y
when every coordinate of x is at least that of y and some is larger.
Every finite point is either maximal under this relation or has a
maximal witness that dominates it. Therefore for **any** coordinatewise
nondecreasing real-valued scalar function defined on this family,
the maximum over its observed finite vectors equals the maximum over
its maximal vectors: f(y)≤f(x) for each explicit witness. This also
holds for any componentwise threshold intersection. The proof does
not assume independence, exchangeability, common variance, a
distribution or a chosen scalar combination. Equal-score distinct
routes are retained; all unknown/unestimable routes remain unresolved.

The exact deterministic implementation verifies the witnesses and
coordinates on all observed routes, and retains the original ledger.
The result is a numerical summary only; a route can still have
distinct later morphology, cadence, source identity or external
vetting. It is not safe to prune such routes in production on this
basis. This is not a proof that the entire adaptive family was
scientifically complete, nor permission to replace any score family.

Results:

- 57 partitioned families, 54 with finite values, 21 with multiple
  finite routes, six with unresolved members.
- All 405 finite route-model instances accounted for: 126 maximal
  and 279 strictly dominated with exact same-family witness.
- All 15 unresolved route-model instances remain explicit; three
  families contain no finite points.
- In 15 of 21 multi-route finite families, the componentwise maximum
  vector is **not attained by any actual route**. In 12 of these
  families even the separate A maximum and B primary maximum are
  not jointly attained. These are counts of dependent observed
  numerical partitions, not independent samples or false-alarm rates.
- Synthetic exactly finite mechanical checks: all 64 small integer
  matrices and 256 threshold-feasibility comparisons pass. The
  (10,1)/(1,10) example illustrates why the stitched (10,10) is invalid;
  these are algebraic test vectors, not synthetic observations.

Two result runs are byte-identical.
RESULT.json SHA-256 43f09abfae65a0e03661ff82786befd63ec403388c9faf13a90cecc66004b1a0;
RESULT.json.gz SHA-256 4be6399ae675ddef20a27368bca62feb8f49c316496c082b30d684e9d100d236.
No local FAP/FPP/NFPP, no approved complete-family scalar, no
eligible independent null controls, and no hybrid sensitivity at
equal FAR demonstrated. This bounded step establishes the necessity
of same-route joint evidence for subsequent calibration without
manufacturing a hybrid improvement.

Original experimental ledger:
https://github.com/Xilonalpha/farafals/commit/e80286a673589632d7065962aa86f410328eb4e5
