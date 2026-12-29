# Observed spacecraft-cadence conditioning on two conserved public regressions

The bounded plan was frozen before computation. It uses four existing
original FITS files, verified against their original SHA-256 receipts and
all FITS HDU checksums, and the eight event clocks already reconciled to
exact official SPOC sector/event in cdfbc30e. There were no new downloads,
new target selections, protected accesses, or Hunter searches.

The two stars occupy different camera/CCDs in S97 (4/1 and 3/4) and the
same camera/CCD in S98 (3/3). The data were joined on integer spacecraft
CADENCENO, not on the target-dependent barycentric TIME. The raw TIME
difference in S97 ranges from -63.6463 to -36.2235 s; in S98 it ranges
from -36.4620 to 24.5725 s. Subtraction of each row's TIMECORR reduces
the maximum absolute difference to 0.44 s and 0 s, respectively, in
the stored numerical representation. A nearest-time match without this
distinction is not a verified spacecraft-cadence join.

| native comparison | S97 different detector | S98 same detector |
|---|---:|---:|
| shared cadence identifiers | 39,335 | 41,332 |
| equal full QUALITY words | 36,946 | 37,046 |
| both QUALITY nonzero | 9,031 | 12,414 |
| first only nonzero | 878 | 3,116 |
| second only nonzero | 0 | 0 |
| both zero | 29,426 | 25,802 |
| descriptive phi, nonzero flag | 0.940738 | 0.844525 |
| both bit 13 (scattered-light exclude) | 6,070 | 9,896 |
| common valid flux/error rows after known-clock masks | 25,018 | 21,591 |

Telemetry-based bits 3, 4, 6 and 8 coincide on both stars in both
sectors. For example, 1,020/1,055 Earth-point rows, 36/41 momentum-dump
rows and 397/88 manual-exclude rows coincide, with no discordance
for those bits. The DRNs explain which flags originate in spacecraft
telemetry and which depend on target/scattered light or detector
calibration. The coincident flags are directly observed, not independent
trials or a claim that the conditional photometric residuals share an
identical correlation.

On common valid rows outside broadened known-event windows, the
predeclared complete-bin increments were evaluated separately in all
eight physical orbit-pairs. The two-minute relative PDCSAP increment
correlations range -0.03182 to 0.01537 across the four different-detector
S97 orbits (5,623–6,549 adjacent increments), and 0.01934 to 0.04218
across the same-detector S98 orbits (5,199–5,628 increments).
Raw SAP range is 0.02653–0.11487 in S97 and 0.02583–0.09693 in S98.
At one-hour and three-hour complete bins some PDCSAP correlations
are larger and negative as well as positive; the eight-orbit range
at three hours is -0.16880 to 0.16879, with only 34–53 adjacent
complete-bin increments per orbit. These descriptive coefficients
are not tested under an IID model and are not estimates of tail
dependence in the adaptive terminal Hunter statistic.

**Consequences for calibration:** detector disjointness by itself
does not ensure disjoint instrument history. Conversely, shared
known masks do not mathematically prove dependence after conditioning
on them. The protocol must condition on exact shared cadence/telemetry
and allow residual dependence at the timescale of transit searches.
Even nearly uncorrelated first differences cannot certify terminal
rank exchangeability or a target-level null rate. Official SPOC
DRNs 132/134 document an iterative TPS de-emphasis of cross-target
cadence peaks. That population-derived adaptive weighting is not an
independent null certificate or an authorized drop-in threshold,
and is not copied into Hunter. No extrapolation to the protected or
reference cohorts, no new p-values, and no FAP/FPP/NFPP are claimed.

Two independent script runs were byte-identical. All steps are
restricted to the original public regression data; no production
component is changed. The wider null-qualification and calibrated
terminal sensitivity requirements remain open.

Sources:
- https://archive.stsci.edu/missions/tess/doc/tess_drn/tess_sector_97_drn132_v01.pdf (Table 1, section 2.2, Appendix A)
- https://archive.stsci.edu/missions/tess/doc/tess_drn/tess_sector_98_drn134_v01.pdf (same sections)
- https://github.com/Xilonalpha/farafals/commit/cdfbc30e6899f1b6f87e3268b033a6508ac44b4c
