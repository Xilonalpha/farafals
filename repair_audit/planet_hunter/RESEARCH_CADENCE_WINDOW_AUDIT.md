# Actual analysis spacing and native-cadence validation

Baseline `d298da4`. No new threshold, auto-alert or FAP activation.

The existing manual Advanced Discovery and XILON FITS selectors now resolve
explicit 20 s and 120 s native products from the verified index, including
ordinary sectors beyond 100, without a second arbitrary eight-product filter
on explicitly requested cadence. Every selected FITS still needs its expected
TIC, sector, quality and TIMEDEL. Automatic selection and its primary gates
were not widened. A special campaign remains opt-in by exact sector. Bundled
products are one verified metadata snapshot; live endpoints can return other
cadences and releases.

Two distinct quantities are now reported: FITS TIMEDEL and the median
successive time gap in the actual BLS input, Δt₅₀. On real TIC 590241/S109,
the nominal 120 s/20 s files furnished 12,173/78,567 verified cadences,
but the existing grouped procedure fed 3,044/3,572 points to BLS, at
480.02/447.29 s median spacing. These numbers must not be described as a
native-cadence search. No production grouping was changed.

## Opt-in reproducible native-cadence experiments

Run the production numerical methods with a research-only ungrouped option:

    python3 repair_audit/planet_hunter/replay-sector-cadences.py /tmp/hcad --pi-mensae --kotlinc /path/to/kotlinc
    python3 repair_audit/planet_hunter/replay-sector-cadences.py /tmp/hcad --lhs3844 --kotlinc /path/to/kotlinc

FITS files are pinned by SHA-256. Discovery peak is fitted on A; the actual
post-fit reference period is used only for the identity comparison. Holdout B
and shift +1/8 period use frozen discovery ephemeris and shape. Known samples
are not a null population, and the 20 s/120 s files from the same observation
share exposures and cannot serve as independent validation sets. References:
[MAST products](https://heasarc.gsfc.nasa.gov/docs/tess/data-products.html),
[Pi Men c cadence study](https://doi.org/10.3847/1538-3881/ac3000),
[NASA LHS 3844 b orbit](https://exoplanetarchive.ipac.caltech.edu/overview/LHS%203844%20b).

| Real host and chronological split | Native 20 s | Native 120 s |
|---|---|---|
| Pi Mensae c, S27 → S28, ordinary band | Wrong peak 6.16457 d; 1/3 held-out with control warning, off 0/2 | Wrong peak 11.70899 d; 0/2 held-out, off 0/2 |
| LHS 3844 b, S101 → S102, 0.35–0.6 d experiment | 0.46283279 d; 41/46 held-out, status PARTIAL, off 0/46 | 0.46293432 d; 46/46 held-out, status REPEATED, off 0/45 |

The research planner enumerates all chronological cuts of each of four
fixed metadata policies (each cadence separately and two fixed preferences)
without selecting a flux-maximized split or counting two products of a sector
twice. Ambiguous revisions are excluded for that cadence; the special
campaign is excluded from all automatic chronological plans. Adaptive Hunter
exports the number of these **unevaluated** alternative cuts. This is not a
claim that all sector subsets have been run, not a proof of independence
across alternative cuts, and not approval for native 20 s operation or a new
short-period alert policy.
