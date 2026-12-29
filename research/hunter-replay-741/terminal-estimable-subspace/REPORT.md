# Identifiable partial GLS contrasts in otherwise unestimable fixed-B routes

This addresses the 15 unresolved route/model instances in the actual
99-route joined ledger, not the already verified full-rank fits.
The 15 instances comprise four unique pass-2 native A-sealed clocks
and an exact standard-direct alias of rank 1, each under the three
frozen reference covariance models. The predeclared plan has SHA-256
ca30d28bbbcfea28e7cd04ceca9a9daea5329f42fc6774938b4064419ec5c137.

For a fixed Gaussian linear model y = X beta + epsilon with positive
definite covariance K, if X has an identically zero column, the likelihood
is invariant to that coefficient. Removing precisely that column does
not change the fitted response family or likelihood. All remaining
coefficients and their linear contrasts are identifiable if the
restricted design has full column rank. A contrast involving the omitted
coefficient is not identifiable. This is not zero imputation or a
different physical model; it is an exact estimable-subspace calculation.

The existing exact grouped input GROUPED_KOTLIN_INPUT.bin SHA
56580995c5f81b098c293cb0741110737ee7df25e40b0a19f1eb37d1c78231f1
contains the prior public B array and native exposure centers. The
original Kotlin trapezoid, grouped OU factor and original private
normal-equation solver/contrast covariance are reused. Independent Python
constructs the analytic exposure profile and dense OU covariance,
whitens with Cholesky, verifies full-design rank 6 by SVD and its exact
one-column null direction, and uses reduced QR for the estimable
coefficients and contrasts. No timing, model parameter, gate, or data
selection was fitted to B.

Actual results: all four quarter-phase templates are identically
zero both BEFORE and AFTER the original A-derived residual mask, in
both implementations. Hence the missing quarter phase is an observation
coverage limitation for these clocks, not caused by that mask. The
remaining template counts are nonzero and the design rank is exactly
six. All 12 partial fits agree: 48 depth/error pairs and 36
contrast/error pairs (168 numeric values). Maximum absolute Kotlin/Python
difference 2.561021056682322e-16 fractional flux. The coefficients and
errors for the missing phase and its contrast remain explicitly null.
The standard-direct route shares the exact rank-1 geometry; it is not
evaluated twice.

The primary signed conditional z values range from -1.66137 to 0.92266
across the 12 fixed models; nothing here justifies a new independently
validated detection. The other available phases contribute useful signed
evidence; they cannot supply the missing quarter-phase comparison. The
full five-phase fit and terminal family remain unresolved. No FAP,
FPP or NFPP, no relaxation of the gate, no new FITS, protected cohort,
provider request, production update or APK. Two Kotlin executions and
independent Python replays are byte-identical.

Reproduction: use the original pinned grouped binary and exact existing
Kotlin sources (original adapter SHA 91500122a31dd143371b4af29318d290bb34b15a0480a0fa04bc5673b4a46c02;
RawFitsCadence SHA 6203d17c606d2038e7c487f6f56910553a7918bdcd17b6cb2b744aef9becd0d7;
HunterJointTransitDiagnostic SHA b2975213a75a6f436ae3b553081758b03cfae359be3083d954867b21dfbab6a2;
HunterCorrelatedTransitDiagnostic SHA c781336f584b8aaa27ba165369aac5899eb5fd3236d6c55f61104231c8ea7494).
Compile RunPartialGroupedBRanks.kt with these 3 sources using Kotlin 2.0.21
target JVM17, then invoke JAR with the original binary to produce
KOTLIN.tsv. Run verify.py with the existing evidence folder to generate
RESULT.json. No raw photometry is recopied here.
