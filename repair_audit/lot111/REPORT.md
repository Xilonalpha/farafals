# Lot 111 — catalog consistency and observational benchmark design
Pre-report screening now blocks high confidence when archival status is rejected, ambiguous, unknown, unavailable or incomplete, even if the detector verdict is favorable. Conservative policy; not a calibrated probability.
Sources consulted 2026-12-17:
- https://exoplanetarchive.ipac.caltech.edu/overview/TOI-5811 — TOI-5811.01 false positive on original host, TOI-5811 B b confirmed on companion, same 6.26-day period. Benchmark must distinguish host identity.
- https://archive.stsci.edu/hlsp/tess-ebs — 4584 catalog entries; not independent ground truth by itself.
- https://doi.org/10.3847/1538-3881/ad29f1 — catalog overlap with planets; avoid treating all EB entries as definitive negatives.
- https://doi.org/10.3847/1538-4365/ade2d8 — nearby-source contamination and single transit limitations.
- https://exoplanetarchive.ipac.caltech.edu/docs/TESSMission.html — TOI includes false positives and known planets.
Benchmark planned: blind period recovery, host-specific labels, independent FITS products, separate unresolved cases. No observational curves downloaded or evaluated in this lot; no Kotlin or Android build. Static assertions only.
