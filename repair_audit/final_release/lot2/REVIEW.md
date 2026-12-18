# Second cumulative SINTESYS review

Baseline: `27ba9e6ef7d0ec87d41974cbacdcd3b2460c2144`. No Gradle, Android SDK, compiler or dependency changes in this lot. Previously validated features were not redesigned. Full CI regression is separate from the new independent checks.

## Newly tested claims

- **FAP:** a preregistered cohort package binds product, source, reviewer and replay bytes. It rejects missing evidence, mixed identities, shared dependence blocks, missing passes and previously used targets. Multiple sectors and adaptive passes contribute one endpoint maximum per TIC. Hashes do not prove review authenticity, statistical independence or null representativeness. Individual and survey FAP values remain unavailable. See the [prospective protocol](../../residual_replay/fap_protocol.md).
- **Mono-transit:** at fixed approximate transit speed, vis-viva gives (a_{apo}/a_{circ}=(1-e)/(1+e)). This is an apoastron scenario under a frozen eccentricity cap and short-arc assumptions, not a model-free lower bound. The circular estimate does not upper-bound the true period. The source correction applies to UI assumptions and saved reports.
- **Relativity:** a luminosity distance cannot be substituted for an angular-diameter distance in a small-angle shadow estimate. GW150914 therefore has no reported angular shadow from that input alone. The ISCO frequency scale is in the source frame, not the measured detector chirp. The Kerr ZAMO inverse lapse is a clock rate factor, not a generic photon redshift.
- **Vacuum climate:** a zero-pressure input cannot yield a vapor atmosphere or a snowball classification from this atmosphere solver. The result gives only a global effective radiative blackbody temperature, assuming unit emissivity and no internal heat. It does not provide a mean surface temperature, ice or ocean coverage.
- **Temporal grouping:** the exact idealized pair fraction for two independent uniform times over the same span (T), within half-window (wleq T), is (2(w/T)-(w/T)^2); cross-window exposure and fitted observation times are not modeled. It is not a detection probability.
- **Numerical cross-checks:** `independent_science.py` reproduces checks against vis-viva, NASA archive TSM/ESM values, independent equations and SciPy Student-t. The production JVM regression compares Kerr radii against independent geodesic polynomial roots, vacuum power against Stefan–Boltzmann balance and magnetosphere pressure/loss against dimensional anchors. These tests are scoped, not observational calibration or proof of general engine validity.
- **Android:** review [the interaction coverage matrix](UI_COVERAGE.md) and the device XML from the exact integration commit. Test source or an emulator bootstrap does not count as a passed interaction.

## Reproduce

From repository root using JDK 21, the committed Gradle wrapper, Android SDK 36 and documented emulator targets:

```sh
python3 -m unittest discover -s repair_audit/residual_replay -p 'test_*.py'
bash ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
bash ./gradlew :app:connectedDebugAndroidTest
# Independent numerical checks: Python + SciPy, Kotlin CLI 2.0.21:
python3 repair_audit/final_release/lot2/independent_science.py
```

[Engine evidence inventory](ENGINE_COVERAGE.md) records method-level coverage and what was not exercised. It does not certify every path in any file.

Primary references: [NASA Exoplanet Archive PSCompPars](https://exoplanetarchive.ipac.caltech.edu/docs/API_PS_columns.html); [Kempton et al. TSM/ESM](https://doi.org/10.1088/1538-3873/aadf6f); [JPL vis-viva derivation](https://ssd.jpl.nasa.gov/orbits_doc.html); [LIGO/Virgo GW150914 source parameters](https://doi.org/10.1103/PhysRevLett.116.241102); [Hogg angular/luminosity distances](https://ned.ipac.caltech.edu/level5/Hogg/Hogg7.html); [Bardeen, Press & Teukolsky 1972](https://doi.org/10.1086/151796); [NASA radiative balance reference](https://ntrs.nasa.gov/api/citations/19680006193/downloads/19680006193.pdf); [Owen & Wu energy-loss model context](https://doi.org/10.1088/0004-637X/775/2/105).

No external reviewer has evaluated this package; it does not represent NASA endorsement, completeness, or production sign-off.
