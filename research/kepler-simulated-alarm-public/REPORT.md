# External false-alarm transformation audit (Kepler DR25)

The NASA [simulated-data documentation](https://exoplanet.ipac.caltech.edu/docs/KeplerSimulated.html), Thompson et al. ([DOI 10.3847/1538-4365/aab4f9](https://doi.org/10.3847/1538-4365/aab4f9)) and [KSCI-19114-002](https://exoplanetarchive.ipac.caltech.edu/docs/KSCI-19114-002.pdf) describe inverted flux and three reordered observing-block experiments. They challenge robustness to instrumental/stellar artifacts but do not guarantee that the transformed populations reproduce the observed false-alarm law. They reuse observations of the same stars, and the transformed target sets are not independent. Inversion can change the distribution of asymmetric artifacts; scrambling may preserve or generate periodicities. We therefore do not use these as certified Hunter nulls, or treat PC dispositions in these runs as confirmed planets or guaranteed false alarms.

## Exact source reconciliation

Four complete public archived TCE metadata tables and the four official [NASA Robovetter output files](https://github.com/nasa/kepler-robovetter) were acquired without supplying any target identifiers. The published output contains 87,782 distinct run/TCE records; the metadata tables contain 87,768, with 14 absent records relative to their declared headers. The official Robovetter outputs supply the missing event dispositions (all FP); no periods or other measurements are imputed. Fixed-width and independent whitespace parses agree on every supplied metadata row. All 87,768 common rows agree exactly on TCE identity, disposition, score and the four vetting flags. No metadata-only TCE is present. Exact source SHA-256, file sizes and run counts are pinned; two complete audits produced byte-identical JSON.

| Run | Official output events | Archived metadata rows | Missing metadata rows | PC dispositions (events) |
|---|---:|---:|---:|---:|
| INV | 19,536 | 19,531 | 5 | 95 |
| SCR1 | 24,213 | 24,209 | 4 | 687 |
| SCR2 | 24,222 | 24,217 | 5 | 685 |
| SCR3 | 19,811 | 19,811 | 0 | 762 |

Across the four outputs, 20,346 distinct hosts have a released transformed TCE. 7,902 such hosts have zero nominal DR25 TCEs in the existing public stellar table. 10,859 hosts occur in two or more transformed runs, including 2,795 present in all four. This is measured cross-run occurrence, not an independence test. Period/MES summaries and fixed period bins in RESULT.json exhibit the effects of the different transformations, conditional on TCE selection, not on all searched targets. The full searched identity rosters for each transformation were not authenticated; no unconditional rate is calculated.

## Previously frozen external frames

Of the 1,189 potential Kepler/TESS hosts with nominal no TCE, **80** have at least one released transformed TCE (14 recur in multiple runs); four hosts receive a PC disposition in at least one transformed run. Of the 809 with available DR2 aliases, **62** have a transformed TCE (12 recur; four hosts receive PC dispositions). There are 1,109 and 747 hosts with no released transformed event respectively, but their inclusion in every transformed search is not established. Repeated host occurrences must not be counted as independent controls. All cohort joins are local to the already frozen nonprotected registries, no private IDs are included, and no roster modifications were made. These records are historical comparison evidence, not measurements of the Android algorithm. Source completeness, authentic null status, astronomical/statistical independence, the full Hunter terminal statistic and the TESS/Kepler transfer law remain unverified. FAP/FPP/NFPP are unavailable; zero certified null controls. No production changes, protected access, target requests or photometry.
