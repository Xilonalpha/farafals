# SINTESYS | Independent scientific review brief

XilonDev · 18 December 2026 · Android research candidate · No institutional endorsement

## Question for reviewers

Does this implementation reproduce a known TESS transit and give a defensible, bounded description of its location? Please assess the time convention, sampling of the box model, event selection, noise estimate and reference position. Independent reproduction using a separate pipeline and inspection of difference images are requested. No new planet is claimed.

## Reproduction

Use the [Kotlin regression workflow](../../.github/workflows/wasp126.yml) on integration-rc123. Record its commit and job result. It downloads both SPOC products for TIC 25155310, sector 98, from MAST and checks their SHA-256 values before Gradle invokes the application engine. The test is installed into the unit test tree only in that job. The normal offline suite needs no 101 MB download. [verify.py](verify.py) separately compares FITS structure, raw padded checksums, timestamps, cadence IDs and flux finiteness. Run it from the root with both downloads present and Astropy and NumPy installed.

The following numbers were measured locally using production Kotlin routines on the JVM. They are regression targets from this input, not independent estimates of astrophysical truth.

| Quantity | Result |
|---|---|
| Product stem | tess2025312202959-s0098-0000000025155310-0298-s |
| Pixel stream | 101,220,480 bytes through end of file |
| Rows | 41,332 at nominal 120 s. 15,991 flagged. All 1,054 nonfinite timestamps fall in flagged rows. |
| Accepted | 25,341 matched timestamps and cadence identifiers. All 121 fluxes finite per accepted pixel row. |
| BLS input | 3,171 points after gap-aware grouping with nominal stride 8 |
| Search interval | 0.5 to 30 days |
| Period and epoch | 3.288894 days, 3991.435340 BTJD |
| Depth and duration | 6,278.7 ppm, 3.083 h, box fit |
| SDE | 8.387 |
| Odd/even difference | 0.893 estimated standard errors |
| Phase 0.5 depth | 83.8 ± 52.0 ppm, approximate SNR 1.61 |
| Pixel difference | 9 usable event windows, 9 control windows, 0.2402 pixel offset |

The PIXELS extension has 2,448 bytes per row. The reader decodes TIME, QUALITY and FLUX, checks the layout of other columns and includes every byte in the checksum. The primary, PIXELS and APERTURE HDUs have CHECKSUM. The empty TARGET COSMIC RAY extension has none. File hashes cover it. The field reference is the PIXELS WCS reference pixel. A thresholded centroid is sensitive to crowding, the point response function and background. There was no measurable control centroid. This does not imply a zero offset or exclude a blended eclipsing binary. The nine windows are single-sector pixel measurements. Do not equate them to a multisector ephemeris count.

The plotted ordinate is flux divided by the local median minus one. The model uses the same sampling and phase bins. The phase 0.5 statistic uses a nonnegative depth, event-to-event scatter and propagated errors with a lag-one inflation factor and baseline uncertainty. It is a screening diagnostic. Clipping, irregular sampling and longer correlations limit interpretation. Eccentric secondaries can lie elsewhere.

## Calibration and scope

The [historical run](https://github.com/Xilonalpha/farafals/actions/runs/50292305537) recorded 19 flags among 12,000 searches. **The calibration interpretation is withdrawn.** For residual r near zero, the old transformation 1 + sign × (r − 1) placed inverted blocks near two. The corrected transform is sign × r. See the [replay and controls](../residual_replay/README.md). Sign changes preserve fragments of real transits and disrupt some correlations. These controls are sensitivity checks, not a population null.

Taking a maximum within each draw accounts for the tested grid in that pass only. SDE measures peak prominence. SNR describes a particular measurement relative to its noise estimate. Neither is a planet probability. A survey FAP requires a prespecified family of targets, sectors, harmonics and residual passes, with the full selection procedure rerun for each null realization. Assess sensitivity to block length and real instrument systematics, split by host, test long-period and single-event cases separately and quantify completeness independently. Close residual periods remain review items even when epochs differ. The exact-repeat check cannot resolve aliases.

Historical [first sample](../rc123_observed/after.txt) and [holdout](../rc123_observed/holdout/kotlin.txt) counts were recomputed from stored tables. The [TOI-663 sector 9 peaks](../rc123_observed/multi/peaks.txt) near 2.599, 4.699 and 7.095 days are a known-system check. The revised masked search was replayed on all 179 pinned files. Host matches alone do not identify a planet. Check period, epoch, harmonics, neighbors and catalog disposition before follow-up. Obtain independent observations and expert validation before claiming a discovery.

## Evidence added on 18 December

The developer reported a successful WASP-126 b phone run (25,341 valid cadences, nine events, nine control windows, 0.24 pixel offset). The installed revision was not captured. The independent sector timing regression for TOI-663 used fitted BLS epochs at BTJD 3719.6703124557876 and 4075.7171759225125. Comparing ΔT/k for k from 1 through 200 with three other sectors yielded the smallest squared residual sum at k = 137. The resulting 2.598882215 d differs by approximately 1.71 s from 2.598902 d in the [NASA Exoplanet Archive](https://exoplanetarchive.ipac.caltech.edu/overview/TOI-663) default ps row retrieved on 18 December 2026. Timing precision is limited by the search grid, finite sampling and epoch fitting. This agreement does not imply a period measurement at catalog precision or unique alias identification.

## Device and export checks still required

On a physical device select the same TIC, sector and cadence. Log app version, available memory and network conditions. Test interruption, retry, rotation, stale target changes and large text. Compare the graph, error labels, row counts, units, provenance and uncertainty with PDF and CSV. Compare each AI statement with its source. Verify live Gaia results including missing data. Research exports have no ExoFOP certification. No APK should be published on this evidence alone.

## Reference material

- [MAST TESS](https://archive.stsci.edu/missions-and-data/tess) and [NASA TPF tutorial](https://heasarc.gsfc.nasa.gov/docs/tess/Target-Pixel-File-Tutorial.html)
- [FITS checksum convention](https://fits.gsfc.nasa.gov/registry/checksum.html)
- [NASA Exoplanet Archive TOI-663](https://exoplanetarchive.ipac.caltech.edu/overview/TOI-663)
- [ESA Gaia Archive](https://gea.esac.esa.int/archive/) and [JPL Horizons observer settings](https://ssd.jpl.nasa.gov/horizons/tutorial.html)
- [LEO-Vetter, flux and pixel diagnostics](https://arxiv.org/abs/2509.10619)

## International positional checks and validation boundaries

For TIC 150428135 the live test uses (97.0967865903209, −65.5793115481931) degrees and a 60 arcsec cone. Query strings, service URLs, client check times and returned row values travel with the report. Times describe retrieval, not catalog epochs. Inspect source identifiers and coordinates before interpreting any match. No proper-motion propagation is applied in this screen. The CSV export is an internal review format. Please compare a fresh device report with the saved evidence, including truncated, empty and unavailable responses.

SIMBAD supplies object types. VizieR I/355/gaiadr3 supplies Gaia DR3 positions and RUWE. B/vsx/vsx and II/366/catv2021 are catalog releases distributed by VizieR. A VSX entry can represent a planetary transit. Exoplanet.eu is filtered locally from its CSV. ESO ObsCore rows describe pointing centers. They cannot establish detector coverage or object identity. Up to 50 rows per service are retained. The live test exercises production parsers and networks. Exact counts can change as services update.

Consult the [control audit](../residual_replay/fap_protocol.md), [NASA DR25 reliability methodology](https://exoplanetarchive.ipac.caltech.edu/docs/KSCI-19114-002.pdf), [VizieR query conventions](https://vizier.cfa.harvard.edu/doc/asu-summary.htx), [IVOA TAP](https://www.ivoa.net/documents/TAP/), [ESO archive](https://archive.eso.org/tap_obs/), [Exoplanet.eu](https://exoplanet.eu/catalog/) and [TESS stellar noise study](https://arxiv.org/abs/2603.10247). No external validation or endorsement is implied.
