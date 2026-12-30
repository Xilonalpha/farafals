# 2026 external astrophysical validation: contrast-curve ablation

Collier et al., AJ 172 247 (5 October 2026), DOI [10.3847/1538-3881/aea4aa](https://doi.org/10.3847/1538-3881/aea4aa). Reproduced directly from the author's [arXiv v2 HTML](https://arxiv.org/html/2608.21560v2), original page SHA-256 1e70d57b9f8496acf5cc80d7b089f3caa47dd6faf0fb04f226eafb5c6ccceb20. The published paper uses contrast-curve ablation as a physical model comparison, not false alarm calibration. Tables 2, 3 and 4 provide all 53 new-candidate imaging rows, 64 newly validated and 16 previously published planets. Appendix Table 8 provides a schema, not the complete per-scenario probability data in this HTML; no missing data are reconstructed.

## Reproduced results
- 68 of 80 selected validated planets have paired FPP calculations with/without high-resolution imaging. All 68 rounded FPPs increase when imaging is omitted; median ratio of rounded reported FPP is 54.247. 49/68 cross the validation boundary, using the authors' flags; one value printed as 0.015 is classified as not dependent, illustrating the hazard of applying thresholds to rounded tabular values. This is a selected outcome set, not 68 independent nulls.
- Of the 53 new-planet imaging cases, all 14 below 1.7 Earth radii depend on their imaging according to the original flags. No general inference about all planets or Hunter's FPP follows.

## Detectability of unresolved eclipsing sources
If the target and a single contaminating source have the same throughput in the same band, and the contaminating source disappears entirely, its maximum diluted eclipse depth is d = r/(1+r), where r is its flux ratio. Therefore the contrast curve would have to reach Delta-m >= -2.5 log10(d/(1-d)) to exclude a single undetected companion capable of producing depth d at that separation.

At 50, 80 and 120 ppm the required contrasts are 10.75, 10.24 and 9.80 magnitudes. **0/53** original contrast curves reach any of those values at either 0.5 or 1 arcsecond. For 300 ppm the counts are 0 and 3; for 800 ppm, 0 and 23. These are idealized conditional comparisons using the reported native-band contrasts; different TESS throughput, spectral colors, other flux sources, PRF wings and geometry require actual modeling. They cannot certify exclusion of any of the 22 unresolved Hunter sources.

Independent SQLite reproduces threshold/paired/contrast counts. Two executions yield an identical RESULT.json. Download the original HTML from the pinned URL and verify the checksum before running audit.py. No source table or private data are redistributed.

No SINTESYS FAP, FPP or NFPP assigned. No change to production, discovery thresholds, populations or protected observations. This provides a current physical explanation for retaining contamination uncertainty when high-resolution constraints are too shallow.
