# Deep Hunt mono-transit audit

**Scope:** the existing single-event analytic inverter. It does not search for transits, confirm a period or companion, infer a confidence percentage/FAP, or certify planetary habitability. It is not the independent RAW FITS BLS path.

## Model and geometry

Use T14 (first to fourth contact) in seconds, stellar mass in kg, stellar radius in m, and fractional depth D = ppm × 10^-6. For a uniform stellar disk, negligible third light, and full overlap at mid-transit, k = sqrt(D) and b ≤ 1−k. A grazing occultation can occur for b < 1+k but fails this particular depth-to-radius inversion. With C = sqrt((1+k)^2−b²), a fixed b, circular orbit, and constant sky-plane transit speed in the short-arc limit, T14 ≈ 2 R_* C sqrt(a/GM_*). The independent reduced expression is P_circ = π² G ρ_* T14³ / (3 C³). Planet mass is neglected. Source: [Seager & Mallén-Ornelas (2003), Eq. 3 and transit model assumptions](https://doi.org/10.1086/346105).

The exact circular contact duration evaluated at the same model orbit is P/π × asin(C/sqrt((a/R_*)²−b²)). Its relative difference from the short-arc duration is diagnostic; it is not an observational uncertainty. For e ≤ e_max, in the short-arc edge-on constant-speed modeling assumptions, the apoastron extreme scales P_circ by ((1−e_max)/(1+e_max))^(3/2). Its corresponding periastron may intersect the photosphere; that scenario is marked nonphysical and excluded from export. P_circ is not an upper bound or a measurement. The default cap of 0.25 is a modeling assumption, not data. Without an independent constraint on e, b, host properties, dilution, and event identification, physical uniqueness and observational error bars remain unresolved; published marginal intervals without their covariances are not treated as an independent period uncertainty.

The model temperature uses Bond albedo 0.30; analytic insolation and the optimistic [Kopparapu et al. HZ screen](https://doi.org/10.1088/2041-8205/787/2/L29) describe only the circular model. Out-of-domain temperatures give UNKNOWN, not a finding of non-habitability. Radius/temperature similarity is not evidence of habitability.

## Published benchmark

[Dalba et al. (2022), AJ 163:61, DOI 10.3847/1538-3881/ac415b](https://doi.org/10.3847/1538-3881/ac415b), discovery and §2.1: TIC 298663873, V≈9.2, TESS S19. Table 2: M*=1.111 M☉, R*=1.636 R☉ and T_eff=5695 K. Table 3: b=0.100, epoch BJD_TDB=2458830.7652 (BTJD=1830.7652), T14=1.0040 d→24.096 h, depth=0.004766→4766 ppm. These are **published parameters**, originally fitted jointly where applicable, not values extracted on the phone and not a blind fit.

Using those values without supplying the published period to the app gives a circular model ≈492.13 d, versus the independently published joint RV+transit orbital period 260.79 d. The known system is eccentric (e=0.3683), outside the default model cap, illustrating why the circular and conditional apoastron results cannot be interpreted as measured periods or confidence limits.

The older TOI-1895.01, TOI-2076 d and TOI-4633 c bundled parameter rows were withdrawn from this benchmark until each complete input tuple can be linked to one specific observation/analysis. This says nothing against their existence or independent literature. Manual inputs remain available. Missing epochs and magnitudes are null, not zero. App research-record JSON carries time convention, source URL/citation, model-only and uncertainty tags; no raw FITS is fetched by this UI.

## Verification and limitations

Executed the production inverter and benchmark input builder, real model DTOs/physics/constants, four MonoTransit scientific regressions and four retained DeepHunt regressions with Kotlin 2.0.21, Java 21 and JUnit 4.13.2. The tests compare the analytic implementation to the independent density and exact-duration expressions, check cubic scaling, reject grazing/impossible/non-finite inputs, require missing inputs to stay null and verify the Dalba separation of model and observed period. Android Compose input/navigation and Room archive interactions are source-reviewed, not instrumented in this environment. Full Android CI remains a separate release requirement.

### Independent raw MAST crosscheck

`python3 repair_audit/mono_transit/check_mast_fits.py /tmp/toi2180-s19.fits` (Astropy 7.0.2 and NumPy) checks the source URL and SHA-256 recorded in `toi2180-s19-photometry.json`. The real MAST product has 18,052 rows, 16,518 finite PDCSAP quality-zero cadences, native 120 s, and the published event in the requested BTJD system. Comparing fixed core and adjoining out-of-event windows at the published ephemeris gives a descriptive 4,336.5 ppm dip (361 core, 566 left, 722 right). It is not expected to match the published joint fit depth of 4,766 ppm exactly: windows, detrending, limb darkening, and fitting differ. This is not a blind search, a fit for T14 or P, or an Android end-to-end execution. Astropy emitted CHECKSUM verification warnings for the LIGHTCURVE and APERTURE HDUs of these exact SHA-pinned bytes; the external content hash matches the retrieved file, but internal FITS checksum validation is not claimed. Keep this as a descriptive crosscheck rather than independently certified calibration.
