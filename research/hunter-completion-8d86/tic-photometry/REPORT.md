# Exact TIC v8.2 TESS-band flux budget for the previously investigated neighbour

A prior MAST bulk TIC-by-Gaia query failed and a cone request timed out.
The official VizieR Harvard ASU TSV mirror now returned the exact
single-source TIC v8.2 catalogue records (HTTP 200) conditioned on
the already known field and precise Gaia DR2 or TIC identifier.
The initial unlocalized multi-ID request returned only the table schema,
which is preserved and was NOT interpreted as an absent source.
The two successful original response TSVs are retained, including their
query URLs and release metadata. No new photometry, protected target
access, AIP or HATS request took place.

The target record TIC 231717326 / Gaia DR2 4771907132001531392 has
Tmag 10.913 ± 0.006 (catalogue values rounded to millimagnitude), matching
the prior MAST TIC value 10.9127 and its sky position. The previously
identified Gaia neighbour 4771907132001529216 is now tied to TIC
231717328: Tmag 15.151 ± 0.006. Both are entries of TIC v8.2,
IV/39/tic82 (Paegert et al.). The neighbour's previous exact one-to-one
DR2–DR3 bridge is retained. Neither returned record declares a
duplicate linkage in m_TIC; this does not certify unresolved companions
or independent observations.

Using the two TESS-band catalog values directly (not applying a Gaia
DR2-to-TESS polynomial to DR3), ΔT=4.238 mag, so the nominal total
TESS-band flux ratio is 10^(-0.4*ΔT)=0.02017437. This is about 1.419
times the earlier Gaia DR3 G-band ratio 0.01421304. A Gaia-G ratio
alone was not a TESS-band dilution estimate. Stassun et al. (2019)
explain that the TIC T magnitude may be model-derived, with systematic
errors larger than the formal scatter, and that colour/extinction
and cool-dwarf treatments matter. The formal quoted errors here cannot
be interpreted as a validated confidence interval or strict bound.

Let F_T denote total target flux, f_T the target aperture fraction
(FLFRCSAP), C the target flux fraction of the actual aperture (CROWDSAP),
r=F_N/F_T from the nominal catalogue values, f_N the neighbour's
aperture fraction, and d_N its intrinsic eclipse fraction. Conditional
on a consistent baseline, the total aperture flux is f_T F_T/C, and
an eclipse of this neighbour contributes a SAP relative loss
C*r*f_N*d_N/f_T. In particular f_N*d_N is in [0,1] and the nominal
maximum SAP loss is C*r/f_T. Reusing the exact A-clock local median
SAP depths from the existing four-FITS analysis, without fitting B:

| sector | observed local median SAP depth ppm | nominal maximum neighbour loss ppm | required f_N*d_N |
|---|---:|---:|---:|
| 97 | 9704.01 | 22299.99 | 0.435158 |
| 98 | 9349.04 | 21353.28 | 0.437827 |

These required products are below unity: the neighbour cannot be
excluded on brightness alone. Its flux would need to be substantially
captured and/or deeply eclipsed. An illustrative independent rectangular
perturbation of ±0.1 mag on each catalogue Tmag (NOT a confidence
interval, not a certified systematic envelope) gives required product
ranges 0.36195–0.52317 and 0.36417–0.52638. No additional dilution
correction is applied to PDCSAP, and the official SPOC physical-fit
depths are kept separate from the local SAP box summaries.

The actual official SPOC PRF-centroid comparison from cdfbc30e favors
the target position (0.06014/0.02064 pixel distance) over that neighbour
(0.85032/0.83803 pixel), but the flux-budget result does not itself
exclude the neighbour, other sources, or unresolved companions.
The fraction of the neighbour's true flux entering the aperture needs
a validated PRF including out-of-stamp flux and uncertainties before
a physical exclusion or scenario-probability calculation. No FPP,
NFPP, FAP, planet confirmation or claim of independent nulls follows.

Reproducible script and two byte-identical result runs. The initial
schema-only response is intentionally retained to prevent a false
catalogue-not-found inference. No retry/expansion of the previously
failed bulk query, no production implementation or threshold change.

Sources:
- https://vizier.cfa.harvard.edu/cgi-bin/VizieR-3?-source=IV%2F39
- https://arxiv.org/abs/2108.04778 (TIC v8.2)
- https://arxiv.org/html/1905.10694 (TIC v8, section II.3.1)
- https://heasarc.gsfc.nasa.gov/docs/tess/UnderstandingCrowdingv2.html
