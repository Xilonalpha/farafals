# Exact metadata space, not search or validation coverage

The worker's Adaptive trace now exposes all chronological subset choices, not
just the previous four fixed-cadence full-window cuts. An ordinary sector
can be omitted or assigned to discovery/holdout with exactly one unambiguous
listed cadence, 20 or 120 seconds. Both groups must be nonempty and every
discovery sector must precede every holdout sector. Native products from the
same sector are alternative inputs, not independent observations. Conflicting
same-cadence revisions and out-of-snapshot or special campaigns are not
silently preferred. The building block uses the current bundled/direct
ordinary-sector policy and does not infer a future archive inventory.

The count has arbitrary precision. Let state 0 mean no selection, 1 mean
discovery begun, and 2 mean holdout begun. Only state 2 accepts after the last
sector. For a suffix with state counts (N_0,N_1,N_2), adding a sector with
(m) cadence choices yields:

[
N'_0=N_0+mN_1,qquad
N'_1=N_1+m(N_1+N_2),qquad
N'_2=(m+1)N_2.
]

Each choice contributes a disjoint interval of ordinal numbers of the
corresponding suffix size. An ordinal can be decoded without scanning earlier
plans; a concrete pair can be ranked back. The two groups cannot alias the
same sector. The receipt contains a SHA-256 metadata identity, count as an
exact decimal string, excluded variants, and when representable the ordinal
of the plan already selected by the production worker. Scientific gating,
computed coverage and the selected production plan are unchanged.

Validation: independent explicit enumeration on a small mixed-cadence corpus,
closed binomial identity for 100 single-cadence sectors (beyond signed long),
and an independent first-holdout index count using the real bundled MAST
L 98-59 roster. Its 47 native products over 27 sectors represent exactly
**7,066,549,719,361** metadata plans in this definition. This is a useful exact
accounting result, not a practical or statistically valid instruction to run
trillions of overlapping trials. These checks do **not** show that arbitrary plans can be
downloaded, fit in memory, or satisfy coverage, SNR, clock, weather/quality
or validation requirements. Plans with reused sectors are not independent
trials. No FAP, completeness or observation count is inferred. The broader
[MAST archive coverage](https://outerspace.stsci.edu/pages/viewpage.action?pageId=428059814)
also distinguishes survey configurations and delivery products.

Reproduce with:
`./gradlew :app:testDebugUnitTest --tests '*HunterChronologicalSpaceTest'`.
