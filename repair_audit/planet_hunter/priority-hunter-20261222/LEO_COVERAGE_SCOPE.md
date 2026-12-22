# Fixed-A cadence coverage review

The worker adds a descriptive fixed-A cadence occupancy histogram and per-event
Rubble sampling ratios on the actual admitted and residual-masked A/B cadences,
including dominant below-threshold trials. Neither quantity is a detection,
FAP, coverage-completeness bound, or veto. A low sampling ratio is not an
astrophysical rejection. The worker's unchanged durable unpromoted receipt
retains these results and exact selected FITS product provenance before cursor
advancement.

Equations from STScI ExoVetter e752373d025efafd764a2534121ff682e6c4b28c
([repository](https://github.com/spacetelescope/exovetter)), BSD 3-Clause;
license and copyright as already retained in sweet/LICENSE. Shift epoch by
an integer number of periods so the upstream fmod expression never
discards earlier samples solely because the original epoch is later.
Rubble uses the observed median timestamp spacing and is undefined for
one-cadence sampled events. Discrete ratios can exceed 1 and are not clamped.
Events with no admitted cadence inside the transit do not get a Rubble value,
matching upstream, and are not inferred absent.

Previous pinned diagnostic pilot (observational development panel, not an
independent test population): exact upstream phase occupancy saturated at 1.0
on all 20 real A/B FITS, including wrong nominees and binaries. Kotlin
prototype parity was exact on 20/20 phase histograms and 8/8 complete per-event
Rubble arrays. The separate upstream LeoTransitEvents study also found median
Chases 1.0 on both binary discovery examples. The published LEO Chases metric
(Kunimoto et al., https://doi.org/10.3847/1538-3881/ae070a) uses different
details, including largest per-transit SES and restriction to at most five
events; full Chases or CHI are not implemented here. No thresholds transferred.
