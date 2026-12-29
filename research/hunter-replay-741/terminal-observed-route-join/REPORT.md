# Gate-aware same-route frontier — actual evidence, not FAP

The original research comparator's numerical frontier is valid only for
coordinatewise monotone scores within the same lane. It cannot safely
discard a point before a nonnumeric eligibility predicate is applied.
A numerically dominating point may have a measured morphology veto or
missing required evidence, while a dominated point may be admissible.
For any finite set X and fixed predicate E, take the Pareto frontier of
{ x in X : E(x) } rather than filtering the frontier of X. The two
operations do not commute. Unresolved points remain unresolved and no
partial record is promoted or substituted by zero.

Using the exact original pre-existing 140-route A/B ledger
(SHA-256 1c92d66586d2644d46400f461d3936b9ba5a540dd586f823d216d91f458648c4)
and the actual cumulative worker artifact 18174495999 in run 52588503037
(SHA 723c99ba0769ed1339a648472335999b550783b6f26a593fff28cb3c057d0d18),
all 99 existing public routes for TIC 231717326 and 259377017 were joined
to the exact actual sealed clock, A score, B gate and morphology receipts.
The residual/pass and exact A/B clock words are checked, with sealed A
rank scores unchanged. No new orbit search, model fitting, data retrieval,
new gate, or protected data. The existing conditional B reference
models are retained separately; the original repeat/coverage and morphology
gates are read from their actual evidence, not adjusted.

Results:
- 99 actual routes, 282 finite conditional route/model records; 15
  unestimable model records remain explicit.
- 64 routes pass both original morphology checks: 10/29 in the first
  target and 54/70 in the second. Five meet the original fixed-B repeat
  rule, four also meet both morphology checks. These are orbit route
  instances, not new planets, independent trials, or alerts.
- Morphology-only, 192 finite route/model instances are admissible.
  Filter-after-reduction retains 27 maximal points; gate-first reduction
  retains 33, i.e. six previously lost route/model records. Three
  of 27 families containing a morphology-pass point would incorrectly
  become empty. The six records correspond to three Kotlin alternative
  rank routes of TIC 259377017 under existing model families. They still
  fail the independent B repeat check (CONTROL_ALERT), so this is not
  a newly validated transit or sensitivity gain.
- Applying both observed repeat and morphology predicates leaves 12
  finite route/model records and nine maximal records. In this small
  observed sample both orders happen to retain nine. No claim is made
  that the operations commute generally. Other veto, identity, novelty
  and coverage requirements remain outside this numerical comparison.

Kotlin (2.0.21, target JVM17) independently implements the gate-aware
reduction with typed PASS, MEASURED_VETO, UNRESOLVED. Equal numeric ties
remain distinct; a missing vector cannot dominate a measured vector.
The mechanical test covers a stronger veto, an even stronger unknown,
an unestimable record, a valid weaker route and an equal valid tie.
The existing 297 route/model records under each of two observed gate
layers yield 594 input rows in 72 lane/model/gate groups. All 72 output
rows match independent Python byte-for-byte, twice. Unknown actual B
repeat is treated conservatively as unresolved, not as evidence of a
false astrophysical signal.

Reproduce with prior pinned evidence in the same folder structure:
python join.py <base> > RESULT.json; python prepare_frontier_input.py <base>;
kotlinc GateAwareFrontier.kt -jvm-target 17 -include-runtime -d frontier.jar;
java -jar frontier.jar FRONTIER_INPUT.tsv and compare to PYTHON_EXPECTED.tsv.
The exact full ledger digest appears in SUMMARY.json; existing evidence
archives are not duplicated. No FAP/FPP/NFPP, no approved exchangeable
null experiment, no independent sensitivity result and no change to
production or the frozen protocol. This is a safe mechanical correction
to future experimental terminal-family assembly, not activation.
