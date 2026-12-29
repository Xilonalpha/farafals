# Physical union of two opaque transit silhouettes — scoped research audit

The projected opaque disks block the light in their **union**, not the sum of the two blocked areas. The integrator merges angular arcs on each radial annulus of a quadratic limb-darkened star, subdivides at disk tangencies/intersections, and integrates with Gauss–Legendre quadrature. A second quadrature averages each exposure over time. See [Pál’s multiple-occultor treatment](https://arxiv.org/abs/1111.1741); this is an independent annular implementation, not Pál’s Green-theorem code. The inputs are local projected foreground trajectories and radii, not inferred orbital geometry.

Six analytic/numerical geometry controls passed: centered uniform-disk analytic area, full geometric containment, separated-disk additivity, partial-overlap analytic lens area, complete stellar coverage, and zero coverage. Real-case midpoint convergence from 24×8 to 72×24 radial/time nodes is checked against 0.01 ppm tolerance. This is not a universal truncation bound at all grazing contacts.

Two later real native 120 s TESS observations use authentic PDCSAP and the existing discovery-only BLS windows from the orbit-refinement manifest. The loop retains central observed rows, avoiding retrospective period/epoch selection. Each case uses a deliberately constructed projected local geometry, not an assertion about the true sky trajectories. A small secondary disk with area 75 ppm of the stellar geometric disk is placed at the primary center, at its projected limb, or disjoint from it; its limb-darkened additive depth need not be 75 ppm. The synthetic **increment** is applied to observed flux through `(1 - average union loss) / (1 - average primary loss)`, with no injection prior to SPOC. Representative results:

| Target / later sector | Selected rows | Fully concealed visible / additive (ppm) | Partial visible / additive (ppm) | Disjoint visible / additive (ppm) |
|---|---:|---:|---:|---:|
| GJ 367 / 36 | 121 | 0 / 85.51 | 46.63 / 85.36 | 85.26 / 85.22 |
| TOI-6255 / 56 | 116 | 0 / 85.45 | 45.76 / 85.26 | 85.17 / 85.11 |

The slight difference between disjoint visible and unconditional additive depth results from referencing the visible increment to the already-occulted primary flux. The paired normalized response scales in the nonzero cases are within 0.003% of one; this is a deterministic intervention check on genuine cadences, not stand-alone detectability. A fully contained secondary has exactly zero added sky-projected blocked area **while contained**, regardless of instrument precision. Fully simultaneous temporal windows, however, need not have contained projected disks. Measurements outside containment may identify the body. Under these windows a model that assumes additive loss incorrectly predicts a depth for a completely hidden body.

```
python3 -m pip install numpy astropy
python3 repair_audit/planet_hunter/replay-mutual-occultation.py /tmp/mutual-fits
```

The runner validates the archived SHA-256, TIC, sector, and all raw on-disk HDU ones-complement checksums. Direct byte checks avoid an Astropy HDU checksum discrepancy on these products when using its higher-level verification, while retaining actual validation of all bytes. It is an offline research replay, not an Android execution or a blind recovery. It does not infer a real secondary, validate orbital geometry, establish sensitivity/sub-100 ppm FAP, or change any production decision.
