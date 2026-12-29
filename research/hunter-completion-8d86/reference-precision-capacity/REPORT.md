# Exact precision-versus-detector geometry capacity of existing reference metadata

The previous reference Kepler crosscheck shows low conditional photometric precision. This analysis uses only prior authorized observation/product metadata and 20,000 official TIC-sector CDPP matches, not stored search outcomes, catalog labels, private external queries or protected memberships. The purpose is to test how much usable geometric capacity might remain for a sensitivity-oriented **prospective** design; it does not select or certify independent null controls.

For each of 140 fixed configurations (user's 50, 80, 120, 300, 800 ppm, seven periods, four CDPP durations), assume complete time hull coverage and independent events for the context proxy. At most floor(span/P)+1 nominal transit centers can be in a hull. Compare depth^2 * count against (7.1 CDPP)^2 on both A/B exactly as rational numbers. The 7.1 is contextual SPOC reference only; no Hunter change, no measured SNR or completeness. The 0.35-day rows remain exploratory below the historical standard range; at short period and long transit duration the geometry may not describe the assumed planet population.

For each eligible pair, use one edge between its A and B sector-camera-CCD nodes. Exact maximum cardinality bipartite matching is independently checked by a deterministic augmenting path proof, SciPy sparse matching, and an equal-size vertex-cover certificate (Kőnig theorem). Geometric disjointness means no shared sector-camera-CCD across selected pairs; it does not establish true independence, as cross-detector spacecraft telemetry and other dependencies remain possible. Source identity, contamination and label adjudication also remain unresolved.

Across 9,979 complete native pairs, 242 A and 237 B detector nodes, 517 edges, the unrestricted exact maximum is 233, reproducing the previous geometry-only capacity. The 140 condition-specific maxima and cardinality/cover checks reproduced byte-identically.

For a fixed illustrative **2-day period, 1-hour transit**, the results are:

| Depth ppm | Contextual eligible pairs (optimistic) | Maximum detector-disjoint pairs |
|---:|---:|---:|
| 50 | 4 | 3 |
| 80 | 34 | 26 |
| 120 | 173 | 74 |
| 300 | 1,629 | 209 |
| 800 | 5,085 | 228 |

For a 3-hour transit at 2 days, the corresponding geometric capacities are 5, 37, 119, 219, 230. The largest observed contextual capacities across the tested standard-range configurations for 50, 80 and 120 ppm are 51, 160, 209 respectively (all at 0.6-day period and 3-hour pulse), but these are retrospective descriptive design envelopes, not a population selection or a claim that those duty cycles are representative.

Thus the existing reference cohort has extremely limited capacity for weak 50–120 ppm signals even under optimistic assumptions; denser period grids cannot create photometric evidence that is not present. A prospective cohort needs a wider public metadata frame with adequately measured precision, actual target identity/provenance and independent adjudication. This also illustrates why the 233 geometric maximum (or any precision-restricted subset) cannot meet the locked 10,000 independent-null protocol. No new null controls, calibrated probabilities, production change or protected access.
