# TOI-1338 b: circumbinary timing replay with a failed out-of-fit forecast

Research only, base `8e08653`. No Hunter routing or FAP change.

[Kostov et al. (2020), Tables 5–6](https://arxiv.org/pdf/2004.07783#page=32) publish a Cartesian barycentric state at BJD 2455186 and predict future transits. We integrate Newtonian gravity with SciPy DOP853; find projected-separation minima by a negative-to-positive crossing of projected relative position dot projected relative velocity; require the planet foreground and projected separation <0.0064 AU (approximate sum of published primary and planet radii). In these unit conventions the documented epoch is BJD-2455000=186; subtract 2,000 days when converting output to BTJD. Positions and velocities are in AU and AU/day, masses in solar masses, and the Newtonian gravitational coefficient is in AU³/(day² solar mass). This is a timing approximation, not the paper's full ELC model with light-travel corrections, photometry, priors, and subsequent planet c. A second integration tightens tolerance and halves maximum step; numerical agreement does not quantify physical predictive uncertainty.

Three official TESS SPOC light curves are SHA-256 pinned in the runner. S6/S10 were used by the original authors in their fit; they are not holdout observations. S27 occurred after the publication and is an out-of-fit timing check. For each frozen center a simple median-flux box uses the median of each side bracket [−3h,−2h] and [+2h,+3h] (half-width h), at least 20 measurements per region, and unchanged native 120-s PDCSAP rejected by production FITS quality rules if flagged. This descriptive value is not a detection probability, fitted depth or red-noise significance. Two controls are fixed ±1 day; neither is assumed a verified null.

| Sector/window | BTJD | Depth diagnostic (ppm, positive = dip) | Counts before / inside / after |
|---|---:|---:|---|
| S6 in-fit physical | 1483.905662 | 2,369 | 101 / 202 / 101 |
| S10 in-fit physical | 1579.044029 | 2,869 | 159 / 310 / 159 |
| S27 frozen physical | 2049.686906 | −239 | 119 / 238 / 119 |
| S27 linear from first two available fitted timings | 2054.735867 | 968 | 119 / 238 / 118 |
| S27 observed published center, post hoc | 2049.951500 | 2,359 | 119 / 237 / 118 |

The numerical forecast is 8.78 minutes earlier than Kostov et al.'s 2049.6930 model forecast, but the **real published timing** in [the later photodynamical study, Table 1](https://doi.org/10.3847/1538-3881/ad4a60) is 2049.9515±0.0034 BTJD. This is +6.35 h after our frozen model center, outside the 7.91 h full window. Do not recenter that result and count the post-hoc check as forecast success. The later paper discusses the second planet; the simple experiment does not attribute all timing error to one physical cause. S27 early negative control lacks coverage, late control is −166 ppm, and the S6 early control hits the approximately 52,885 ppm primary eclipse. The latter illustrates why fixed shifts in an eclipsing binary cannot automatically be treated as pure null controls. The linear comparison's dip is not a recovery at the observed time.

Reproduce from repository root with `python3 repair_audit/planet_hunter/replay-toi1338-timing.py /tmp/toi1338` (SciPy, NumPy, Kotlin CLI and JVM; automatic public MAST retrieval). The harness executes exact production Kotlin FITS parsing; the timing integration and descriptive box are isolated research controls. No blind detector, production readiness, Android runtime, or general efficacy is implied.
