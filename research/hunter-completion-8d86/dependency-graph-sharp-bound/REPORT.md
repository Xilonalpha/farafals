# A sharp all-zero tail bound under detector-level graph dependence

**Scope: conditional mathematical feasibility, not measured FAP or
an astronomical independence certificate.** This addresses whether using
all 9,978 historical paired targets, rather than selecting a strictly
detector-disjoint sample, could rescue the existing 1% tail confidence
requirement merely by invoking a dependency graph. No protected target,
raw light curve, new provider call, threshold change, or new experiment on
the engine. The prior pinned aggregate geometry has 517 distinct edges,
479 detector-sector vertices, and equal-size verified matching and vertex
cover of size 233. Its 9,978 scoped A/B outcomes are not full terminal
null trials. Actual independent certified null units remain zero.

For a **fixed** terminal score threshold, let each fully adjudicated null
target hypothetically have a Bernoulli exceedance X_e with common
marginal probability p. Represent its two detector-sector instances by an
edge e in the bipartite graph. Assume that sets of target edges with
disjoint endpoint unions are jointly independent, allowing arbitrary
dependence inside detector-sharing sets. This is stronger than merely
observing shared detector settings; it has **not** been demonstrated
in our astronomical data. It is the usual kind of dependency-graph
hypothesis discussed by [Janson, 2004](https://doi.org/10.1002/rsa.20008),
not an assumed effective sample size.

Let m be the maximum size of a matching. It is also the minimum vertex
cover size for a bipartite graph (Kőnig theorem; the actual aggregate
already certifies both equal-sized witnesses, using the earlier
[Hopcroft–Karp](https://doi.org/10.1137/0202019) matching audit).

1. A maximum matching gives m mutually independent Bernoulli variables.
   Hence P(all enrolled targets have X_e=0) ≤ (1−p)^m.
2. This bound is **sharp**. Take a minimum vertex cover C, let its m
   independent latent Bernoulli variables be Z_v, and deterministically
   assign each target edge to one of its endpoints in C. Set X_e=Z_v
   for that assignment. Every marginal is p, and any non-adjacent
   edge collections use disjoint latent sources, so the dependency
   assumption holds even for whole disjoint collections. Every vertex
   in a minimum cover has at least one edge whose other endpoint is
   outside C (otherwise dropping it remains a cover); thus every latent
   is used. All target variables are zero exactly when all m latents
   are zero, with probability (1−p)^m. Parallel target edges do not
   change the proof.

Consequently, a graph-only model cannot improve the worst-case evidence
from a zero-event outcome by using all repeated detector targets.
On the actual archived geometry m=233, with the **hypothetical** common
marginal p=0.01, the sharp all-zero probability is 0.096161303393148760,
strictly greater than the approved one-sided alpha=0.025 (exact integer
comparison 40×99^233 > 100^233). A nonrandomized test that rejects p=1%
on an all-zero observation is therefore not uniformly level 0.025 over
this model. Even in the favorable imagined case that all targets were
valid complete blind null trials and observed no exceedance, the sharp
uniform one-sided upper confidence endpoint on zero is
1−0.025^(1/233)≈1.5707432%. Any randomized test could reject on zero
with probability at most 0.25997984 under that same size condition.
At least 368 disjoint independent units are necessary for the uniform
1% all-zero guarantee in this model; this does not replace the original
10,000/12,000 design.

This proof is stronger than the earlier *strict selection* capacity
calculation: even allowing a statistical model to use every repeated
target, no distribution-free gain from that dependence graph alone is
guaranteed for all-zero binary exceedance data. It does not show perfect
correlation in any real detector, rule out models with additional
validated constraints on within-detector dependence, or cover every
possible score-based method that uses richer independently validated
information. Calibration of conditional noise laws or a demonstrably
finer dependence model remains essential; merely pooling historical
non-promotions, estimating a raw-flux correlation, or collecting more
targets in the same graph cannot justify an astronomical probability.
No original protocol modification is proposed by this result.

Verification: `python verify.py ../reference-score-dependence/DETECTOR_DESIGN_RESULT.json`
with the original public aggregate SHA-256 in the script. Independently
enumerated every simple 3×3 bipartite graph (512), all 1,479 minimum
covers, 16,620 disjoint-edge-subset checks and 53,937 exact joint
Bernoulli mass checks; also verified parallel edges. The rational
construction and theorem, not simulated astronomy, establish the
conditional sharpness. No FAP/FPP/NFPP value is inferred for Hunter and
no new eligible nulls are created.
