# Terminal calibration — evidence limits and prospective design, 25 Dec 2026

**Research only.** This does not amend the original frozen protocol, enable FAP/FPP/NFPP, touch protected identities or observations, or claim equal-FAR detection improvement. It records new finite calculations using nonprotected aggregate evidence and a prospective conditional-test alternative requiring validation before implementation.

## 1. Dependence-robust finite identification

For a fixed attempted list of N units with a observed positive binary outcomes, z observed negatives and m=N−a−z unresolved, the completed-list fraction is sharply in [a/N,(a+m)/N]: assign the unresolved outcomes all zero or all one to attain the endpoints. No sampling or independence assumption is needed. This is a deterministic identified set, not a population confidence interval.

Authenticated existing nonprotected **scoped standard Kotlin A/B numerical-promotion** replays: N=10,000, a=0, z=9,978, m=22. Therefore the possible completed scoped numerical-promotion fraction is **0–0.22%**, even under arbitrary dependence and missingness. This is not a false alarm rate: truth labels and complete adaptive whole-worker maxima are absent. If an external lower bound K>0 on the number of true null units existed, the scoped finite-list false-alert fraction could be bounded above by min(1,(a+m)/K). Hypothetically K≥2,200 would suffice for the scoped 1% bound; actual certified K=0. Without it, the conditional fraction is unidentified (or undefined when no null exists). Exact complete homogeneous whole-family outcome count is zero for this frame; its completed-list bound is [0,1], not the scoped 0.22%.

Reference for partial identification with missing data: Horowitz & Manski (1998), https://doi.org/10.1016/S0304-4076(97)00077-8. Published TESS LEO-Vetter https://doi.org/10.3847/1538-3881/ae070a describes QLP M-dwarf detections under scrambling, not a complete native-120s target/whole Hunter family of independent adjudicated nulls. Kepler DR25 and simulated TESS ETE6 do not establish that population. No provider data retrieved for this review.

## 2. Prospective synchronized conditional rank combination (not adopted)

Primary methodology: Hemerik & Goeman (2018), https://doi.org/10.1007/s11749-017-0571-1; Winkler et al. (2016), https://doi.org/10.1002/hbm.23115; Phipson & Smyth (2010), https://doi.org/10.2202/1544-6115.1585.

Let G be a finite transformation group, with distributional invariance under the precisely stated whole-family null, conditional on frozen exogenous metadata M. Include identity and m−1 independent uniform draws from G with replacement. Rerun the same complete, deterministic adaptive search family for each transformation (freeze all exogenous inputs, policies, software, and common randomness). Each run yields a vector X_i with one oriented raw extremum per **predeclared** lane. Structural absence is a typed least-value sentinel; incomplete, censored, corrupted, unverified or unknown outcomes invalidate the entire orbit, never imputed as zero. The same semantics must apply to the identity and every resample.

In each lane l, define inclusive upper-tail rank r_il = count_j(X_jl >= X_il). Combine synchronously with T_i=min_l r_il. The inclusive global null rank p_i=count_j(T_j<=T_i)/m. Under the invariant group null and conditional on the orbit, the identity row and all independently uniform transformations are exchangeable. Lane ranks, minimum and global rank are permutation-equivariant. For any integer k, at most k members can have inclusive global rank <=k; ties are conservative. Thus p_identity is super-uniform conditional on the orbit. This uses no numerical comparability of scores or independence between lanes. It is a global conditional test, not a planet probability, external operating rate, or calibrated candidate-level FPP. Non-invariant residual transformations, adaptive outcome-based selection of lanes, failed branches, or an incomplete worker invalidate this result.

For 1% rank resolution m≥100 including identity; m=200 resolution 0.005. This is only granularity, not demonstrated power or rejection. Transformation replicas are NOT independent physical null units and cannot fill the 10k or 12k frame. Even zero alerts on 367 truly independent null units gives one-sided 97.5% exact binomial upper >1%; 368 gives upper <1% (illustrative minimum, NOT replacement for frozen 10k/12k design). Current evidence lacks valid invariant null transformations, complete worker/ABI receipt of all adaptive lanes, and independent external null qualification. No statistic enabled. Prospectively this approach could eliminate separate independent lane-scale maps, not these three blockers.

## 3. Shared FAR and paired sensitivity: planning, not empirical power

For an independent physical-host block evaluated by both methods on the same blind, fixed search family, let d=P(discordance), g=P(hybrid-only win)−P(standard-only win), q=(d+g)/(2d). Conditional on D discordances, a one-sided paired exact sign/McNemar test at alpha=.025 rejects for W≥c(D), where Pr(Bin(D,.5)≥c)≤.025. For N independent blocks, D~Bin(N,d) and power is the exact binomial mixture over D with W|D~Bin(D,q). One predeclared recovery per physical-host block; repeated injections on the same host are not independent. Values below are hypothetical design points, not acceptance thresholds or estimates of Hunter performance.

| True gain (percentage points) | Total paired discordance (%) | First N at 80% power | First N at 90% power |
|---:|---:|---:|---:|
|5|10|337|431|
|5|20|658|867|
|5|30|975|1291|
|5|40|1291|1714|
|10|10|78|91|
|10|20|168|215|
|10|30|249|325|
|10|40|329|433|

At hypothetical N=36 independent blocks, power for +5 points is 2.37–4.11% across these discordance values. Six independent discordant wins all in favor of hybrid are the first nominal one-sided exact rejection (5 wins p=.03125, 6 p=.015625). This is a power analysis; the actual archived 36 hosts have not been established independent and no significance or gain is asserted.

Equal nominal cap is NOT equal FAR. Before evaluating sensitivity, establish matching/equivalence of actual operating points or a predeclared operating curve on the same independent adjudicated complete-family nulls. If paired null outcomes hypothetically have zero discordances on N independent blocks, 97.5% one-sided exact upper for absolute FAR difference is conservatively 1-.025^(1/N). At N=10000: 0.03688 percentage points; N=12000: 0.03074 pp; N=36: 9.739 pp. For hypothetical 0.1 pp and 0.05 pp precision margins, best-case N=3688 and 7376. These are illustrative precision calculations, not new margins or claims of zero actual discordances. Preserve the existing one-sided 97.5% protocol and 1% target; do not activate or evaluate protected populations without prior conditions and explicit approval.

## 4. Completion conditions

To close the scientific gap, require complete, verified adaptive-family outcome/score receipts for actual Kotlin whole-worker and native status ABI; source identity, original cadence/product/mask/coverage and independent or justified dependence-aware control sampling; calibrated terminal null procedure with prospectively frozen statistics, transformations and rules; then independent whole-family false-alarm evaluation at the existing protocol and blind paired recovery evaluation at matched operating points. Measured secondary windows and astrophysical model validity/convergence are distinct requirements for FPP/NFPP, and do not substitute for FAP. No protected data opened; no production, APK or provider action.
