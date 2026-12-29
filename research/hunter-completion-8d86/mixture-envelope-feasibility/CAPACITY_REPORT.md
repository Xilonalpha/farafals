# Feasibility gate: mixtures do not remove the conservative sampling-capacity obstacle

Research only. The previous exact detector-sector nonreuse geometry result is reused, not recomputed: current reference matching 233; native archive 872 normal and 880 generous upper bounds (including special sector 1751), FFI 896 not cadence-compatible by assumption. `MISSION_CAPACITY_RESULT.json` exact SHA 1dfebb4d2d46939d87f1878616c5691ad83eb2b0af87f52aaadfb4cae95c899c. These limits presume two CCD-sector instances consumed per target's disjoint A/B plan; not independent-null counts or actual physical limits on statistical independence. No new FITS or protected identities. The alternative mixture method reduces required *truth certification*, not independent sampling or complete endpoint requirements.

## Single phase, best case zero exceedances

For one-sided 98.75% upper bound (as in the hypothetical two-bound 97.5% mixture design), zero exceedances and proved null prevalence lower bound L, the minimum n solves `(1-.01 L)^n ≤ .0125` under exact binomial independence. Results are checked by exact rational power comparisons at n and n−1 (not floating point).

| L | min independent mixed units | two phases at this tail error allocation |
|---:|---:|---:|
|5%|8,762|17,524|
|10%|4,380|8,760|
|25%|1,751|3,502|
|50%|875|1,750|
|75%|583|1,166|
|90%|485|970|
|100%|437|874|

The existing strict reference matching of 233 is insufficient even in the impossible best case L=1 and zero whole-family exceedance. Near the upper native capacity, the one-phase design only works with a large, sound prevalence lower bound. Original 10k/12k frozen sample sizes not modified. These figures are design assumptions, not astronomical observations, and do not recommend reducing confidence.

## Stronger mathematical no-go for this particular simultaneous-confidence alternative

Suppose we require two complete independently sampled mixed phases (calibration and independent validation), a shared audit for prevalence, and **simultaneous** one-sided 97.5% confidence through the proposed exact Clopper–Pearson plus union-bound allocation. This is a conservative proposed joint confidence design, **not an assertion that the frozen existing protocol specifies this exact allocation**. Give the alternative every advantage: zero observed tail exceedances in both phases, all m audited units truly and rigorously null, audit may reuse units in these samples (no independence needed between estimates for union bound), m≤N and n_c+n_v≤N under usual geometric nonreuse, no unknowns, no source or coverage deficiencies. Let δ_a>0, δ_c>0, δ_v>0 be confidence error allocations with total ≤.025. Under all-success audit, exact lower null prevalence is L=δ_a^(1/m)≤δ_a^(1/N). Put x=δ_a^(1/N)∈(0,1). To obtain upper tail ≤.01L with zero observed events, δ_i≥(1−.01L)^n_i≥(1−.01x)^n_i. By AM–GM and total capacity,

    δ_a+δ_c+δ_v ≥ x^N + 2(1−x/100)^(N/2) = f_N(x).

For even N, f_N is convex: both positive power terms have nonnegative second derivative on [0,1]. For rational x0, f_N lies above its tangent; its global minimum is therefore bounded below by min(f_N(x0)−x0 f'_N(x0), f_N(x0)+(1−x0) f'_N(x0)). Exact integer-rational arithmetic verifies:

| Conservative capacity N | rational tangent x0 | global lower bound on allocated error (rounded down by 10^-12) |
|---:|---:|---:|
|872|989797/1000000|0.026281442647|
|880|197969/200000|0.025211187759|
|896|989937/1000000|0.023285962911|

**For the generous normal-native design N≤880, every allocation in this particular CP+Bonferroni two-phase design needs more than the permitted .025 combined error, even with perfectly successful audit and zero events.** Exact strict positive gap at N=880 is at least 0.000211187759. This is not a new sample-size requirement, physical impossibility, or claim about other confidence constructions; a known deterministic prevalence, direct null-only inference, independent audit outside the same capacity, different joint method, or physically justified finer dependence model have different conditions. FFI row does not rule out by this bound, but cannot be imported as interchangeable data. No claim that 880 truly independent units exist. Do not select or relax any thresholds, mix missions or access protected populations to overcome this mathematical constraint. The smaller-audit 10/100 example in REPORT.md remains mathematically correct conditional on 10k representative independent complete endpoints, which this strict geometry cannot supply.

**Practical conclusion:** the mixture alternative may reduce the number of certifiably null labels only if sample representativeness and dependence are solved. The existing strict detector-sector nonreuse design is not a route to complete the scientific mandate, even if a new mixture protocol were approved. Continue only on a physically defensible finer-grained dependence validation using actual terminal outcomes, or another demonstrably valid external null reference law. No massive same-design collection or repeated diagnostics. The original protocol remains sealed and unchanged; FAP/FPP/NFPP not calibrated.

Reproduce `capacity.py` with exact existing geometry result, no downloads; output CAPACITY.json SHA a47206efcf1e8d76459971c4b8dcd54da724777b974385e5c9347f8c8fd24ea3. The lower bound uses integer rationals; the decimal display is rounded down by exact floor. No optimizer used for decision; rational tangent points are just fixed numerical witnesses.
