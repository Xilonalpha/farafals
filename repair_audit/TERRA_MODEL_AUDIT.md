# Terra edition: executed formulas, model scope, and references

## Hydrostatic pressure is now a TEOS-10 Reference Ocean calculation

With depth (h) positive down, the pressure equilibrium equation is (dP_{sea}/dh=\rho(P_{sea})g(\phi,h)). Its separable fixed-state reference solution has
`H_ref(p) = integral(0..p) [1/rho_ref(P)] dP = g0(latitude) * (h + 0.5 * gamma * h^2)`.
Both sides have units J/kg = m²/s². `gamma = 2.26e-7 /m`; the TEOS expression for g0 depends on latitude. Standard Reference Ocean salinity is 35.16504 g/kg and conservative temperature is 0 °C. The pressure polynomial is the Reference Ocean specialization discussed in the [TEOS-10 pressure/height notes](https://www.teos-10.org/pubs/gsw/pdf/p_from_z.pdf) and [GSW reference implementation](https://github.com/TEOS-10/GSW-C/blob/main/gsw_oceanographic_toolbox.c). Kotlin inverts it by monotone bisection; this is not reproduced GSW's modified Newton method. Because the derivative of enthalpy in pascals is the pressure-varying specific volume, compressibility is included. This is not a full arbitrary-temperature/absolute-salinity EOS or a hydrological survey.

The implementation returns sea pressure in dbar (1 dbar = 10,000 Pa) and converts to absolute pressure using 101,325 Pa unless the caller explicitly supplies a different surface pressure. The Hadal catalog displays absolute pressure divided by 101,325 Pa, not gauge pressure or “bar”. Negative, nonfinite or beyond-11,500 m depths and invalid latitudes return unavailable. The operational depth cap is not a statement of measurement accuracy or a claim that the full TEOS-10 75-term fit is valid for arbitrary conditions at those depths. The known Challenger catalog row uses approximate latitude 11.37°; other curated rows without a verified location retain an explicitly reference equatorial calculation rather than inventing a site latitude. The 10,994 m input is the existing catalog depth and not endorsed here as a new survey; published depths and their reference surfaces differ (see [Greenaway et al.](https://doi.org/10.1016/j.dsr.2021.103644)). Actual site pressure requires local gravity, temperature/salinity and atmospheric conditions, and uncertainties. `computeSubglacialPressureAtm` is separate: a fixed-density ice overburden at the ice/water interface, plus standard atmosphere. It does not combine a local ice-borehole measurement with mean bathymetry. It is not seawater conversion, hydrologic head, or in-situ pressure.

External GSW-Python 3.6.23 `p_from_z(-depth, latitude)` reference values:

| Depth (m) | Latitude (°) | Sea pressure (dbar) |
|---:|---:|---:|
| 0 | 0 | 0 |
| 1,000 | 0 | 1007.9643846831 |
| 5,000 | 45 | 5100.9023506274 |
| 7,000 | 0 | 7154.2938081142 |
| 7,000 | 90 | 7192.7892720034 |
| 10,994 | 11.37 | 11335.7403423802 |
| 11,500 | -60 | 11915.7089624121 |

At the Challenger fixture this gives about 113.36 MPa sea/gauge and 113.46 MPa absolute, or 1119.75 standard atmospheres absolute. These are comparison points for a reference model, not recommended display precision or independently observed pressure. Reproduce the test inputs with `python3 -m pip install gsw==3.6.23`, then `import gsw; print(gsw.p_from_z(-10994, 11.37))`. The app needs no Python package.

## Which code actually runs

| Topic | Executed path | Evidence and limits |
|---|---|---|
| Ocean pressure | `loadGeophysicalModels → getHadalTrenchCatalog → computeHadalPressure → TerraHydrostatic` | TEOS-10 reference calculation above. [GEBCO_2026](https://www.gebco.net/news/release-gebco2026-grid) reports 28.7% seabed mapped to modern standards globally; it is not a trench-specific coverage or pressure measure. |
| Mantle water | Initial view and `updateMantleWaterSlider → computeMantleHydrationBudget` | Approximate assumed transition-zone mass 1.4×10²³ kg times a uniform *bulk* scenario water mass fraction. At 1.5% the arithmetic gives 2.1×10²¹ kg / 1.4×10²¹ kg reference oceans = 1.5. Approximate shell mass scale is consistent with (4\pi (r_{410}^3-r_{660}^3)/3\) for Earth radius ~6,371 km and scale density ~4,000 kg/m³; not a new inference about global composition. [Pearson et al.](https://doi.org/10.1038/nature13080) is local inclusion evidence. The single-mineral water concentration or lab capacity does not apply to a uniform bulk mantle; neither 1.5 ocean equivalents nor a slider-scaled subduction flux is observationally established. [van Keken et al.](https://doi.org/10.1029/2010JB007922) independently model water flux by slab and depth, not a contemporaneous transition-zone flux derived from this mass fraction. Flux unavailable. |
| Isostasy | Initial view and `updateIceMeltSlider → computeIsostaticRebound` | Airy local-equilibrium unloading scenario (\Delta h=f h_{ice}\rho_{ice}/\rho_m\), with 917/3300 in consistent kg/m³. At f=0.5 for the assumed 2160 and 4200 m columns: ~300.1 m and ~583.5 m, not a forecast or displacement measurement. No flexure, time dependence, unloaded solid-Earth gravity redistribution, variable loading or viscoelastic GIA. [Barletta et al.](https://doi.org/10.1126/science.aao1447) give local GPS uplift **rate** in mm/year, not directly comparable. |
| Glacial sea level and land | Same rebound path | Independent Bedmap2 total SLE reference 58.3 m scaled under a uniform fraction of sea-level-contributing ice. [Morlighem et al.](https://doi.org/10.1038/s41561-019-0510-8) distinguish BedMachine (57.9±0.9 m) from Bedmap2 (58.3 m). Coastline/hypsometry and land exposure unavailable. Fixed volume is an assumed scenario reference, not a BedMachine extraction. [Otosaka et al. IMBIE](https://doi.org/10.5194/essd-15-1597-2023) observed 2671±530 Gt Antarctic loss 1992–2020 (≈92±18 Gt/yr when divided by 29 years); this is not an annual prediction. |
| Geomagnetic drift / MHD | Initial view and year control `simulateGeomagneticDecayAndDrift` | Despite the historical method name no simulator runs: only [NOAA/BGS December 2025 report](https://www.ncei.noaa.gov/sites/default/files/2025-12/WMM%20SoGF%20Dec2025%20508.pdf) mean north magnetic dip-pole motion (~36 km/yr from its 2025 assessment window) as a dated reference. No per-year values outside the window, absolute SAA min, quantitative decay/risk, polarized particle exposure, IGRF field evaluation or MHD solver. SWPC alerts in live feed are a distinct dataset, not validation of such a solver. [BGS](https://www.bgs.ac.uk/news/update-to-essential-scientific-reference-maps-reveals-new-movement-of-the-earths-magnetic-field/) describes model secular variation and weak field regions, not a ±50 year projection. |
| Continental drift | Literature text only in this Terra module; no call chain or plate-motion data solver found | Neither plate kinematics nor a future reconstruction runs. Do not equate geomagnetic-pole drift with tectonic movement or geological continental drift. |

The tests validate units, domain boundaries, conditional arithmetic and reference agreement. They do not independently verify every curated static catalogue record, geophysical observation, or long-term projection, and this work is not external specialist review.
