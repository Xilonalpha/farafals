package com.synthesis.data.repository.exoplanet

import com.synthesis.domain.model.exoplanet.*
import com.synthesis.engine.exoplanet.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AdvancedDiscoveryRepository @Inject constructor(
    private val biosignatureEngine: BiosignatureTechnosignatureEngine,
    private val dilutionEngine: DilutionDeBlenderEngine,
    private val harmonicStitcherEngine: MultiSectorHarmonicStitcherEngine,
    private val climateEngine: EnergyBalanceClimateEngine,
    private val skyRadarEngine: TransitSkyRadarEngine,
    private val platoEngine: PlatoAsteroseismologyEngine,
    private val jwstEngine: JwstTransmissionSpectroscopyEngine,
    private val exomoonEngine: ExomoonTidalOceanEngine,
    private val spaceWeatherEngine: SpaceWeatherMagnetosphereEngine
) {

    fun getCuratedPlatoAsteroseismicTargets(): List<PlatoAsteroseismicResult> {
        return listOf(
            platoEngine.solveStellarAndPlanetaryProperties(
                starName = "HD 219134 (K3V KPF Asteroseismology • Li et al. 2025 • TIC 283722336)",
                ticId = "283722336",
                nuMaxMicroHz = 4651.0,
                deltaNuMicroHz = 182.799,
                teffK = 4699.0,
                metallicityFeH = 0.08,
                observedTransitDepthPpm = 355.0
            ).copy(
                literatureProvenance = "Keck KPF, Li et al. (2025), doi:10.3847/1538-4357/adc737: ν_max = 4651 ± 301 µHz, Δν = 182.799 ± 0.069 µHz, [Fe/H] = 0.08 ± 0.06 dex (Rosenthal et al.); adâncimea este o intrare aproximativă pentru comparație. Vârsta lor din modelare evolutivă, 10.151 ± 1.520 (stat.) ± 0.810 (sist.) Gyr, nu este proxy-ul calculat aici.",
                isHistoricalBenchmark = true
            ),
            platoEngine.solveStellarAndPlanetaryProperties(
                starName = "TOI-197 / TIC 441462736 (TESS Oscillating Subgiant • Huber et al. 2019)",
                ticId = "441462736",
                nuMaxMicroHz = 430.0,
                deltaNuMicroHz = 28.94,
                teffK = 5080.0,
                metallicityFeH = -0.08,
                observedTransitDepthPpm = 900.0
            ).copy(
                literatureProvenance = "TESS S2, Huber et al. (2019), doi:10.3847/1538-3881/ab1488: ν_max = 430 ± 18 µHz, Δν = 28.94 ± 0.15 µHz. Adâncimea este o intrare rotunjită; rezultatele aplicației provin din scalare, nu din modelarea evolutivă a studiului.",
                isHistoricalBenchmark = true
            )
        )
    }

    fun getCuratedJwstSpectra(): List<JwstTransmissionSpectrumResult> {
        return listOf(
            jwstEngine.synthesizeJwstSpectrum(
                planetName = "WASP-39 b (Model Transmisie JWST • Ref. Alderson et al. 2023)",
                hostStar = "WASP-39 (G8V)",
                planetRadiusEarth = 14.3,
                planetMassEarth = 89.0,
                stellarRadiusSun = 0.93,
                equilibriumTempK = 1166.0,
                stellarTeffK = 5485.0,
                jMagnitude = 10.66,
                kMagnitude = 10.20,
                hasPhotochemicalSo2 = true
            ),
            jwstEngine.synthesizeJwstSpectrum(
                planetName = "TRAPPIST-1 e (JWST Theoretical Sensitivity Model)",
                hostStar = "TRAPPIST-1 (M8V)",
                planetRadiusEarth = 0.92,
                planetMassEarth = 0.69,
                stellarRadiusSun = 0.119,
                equilibriumTempK = 251.0,
                stellarTeffK = 2566.0,
                jMagnitude = 11.35,
                kMagnitude = 10.30,
                hasPhotochemicalSo2 = false
            )
        )
    }

    fun getCuratedExomoons(): List<ExomoonTidalOceanResult> {
        return listOf(
            exomoonEngine.analyzeExomoonAndTidalOcean(
                moonName = "Kepler-1625 b-I (Model Mareic • Candidat Neconfirmat • Teachey & Kipping 2018)",
                hostPlanet = "Kepler-1625 b (Jovian Gas Giant)",
                hostStar = "Kepler-1625 (G0V)",
                planetMassJupiter = 3.0,
                stellarMassSun = 1.08,
                planetSemiMajorAxisAu = 0.87,
                moonMassEarth = 10.2,
                moonRadiusEarth = 3.8,
                semiMajorAxisMoonKm = 3_000_000.0,
                orbitalEccentricity = 0.05,
                surfaceTemperatureK = 240.0
            ),
            exomoonEngine.analyzeExomoonAndTidalOcean(
                moonName = "Kepler-1708 b-I (Model Mareic • Candidat Neconfirmat • Kipping et al. 2022)",
                hostPlanet = "Kepler-1708 b (Cool Gas Giant)",
                hostStar = "Kepler-1708 (F8V)",
                planetMassJupiter = 2.0,
                stellarMassSun = 1.15,
                planetSemiMajorAxisAu = 1.64,
                moonMassEarth = 1.0,
                moonRadiusEarth = 2.6,
                semiMajorAxisMoonKm = 1_450_000.0,
                orbitalEccentricity = 0.012,
                surfaceTemperatureK = 190.0
            )
        )
    }

    fun getCuratedSpaceWeatherAssessments(): List<MagnetosphereShieldingResult> {
        return listOf(
            spaceWeatherEngine.evaluateMagnetosphereAndShielding(
                planetName = "TRAPPIST-1 e (M-Dwarf High-XUV Space Weather — Scenariu)",
                hostStar = "TRAPPIST-1 (M8V)",
                semiMajorAxisAu = 0.029,
                planetMassEarth = 0.69,
                planetRadiusEarth = 0.92,
                rotationPeriodHours = 146.4,
                coreMassFraction = 0.33,
                stellarWindVelocityKms = 600.0,
                stellarWindDensityProtonsCm3 = 2500.0,
                stellarXuvFluxEarthUnits = 120.0
            ).copy(
                assumedScenarioInputsNote = "Repere publicate (Agol et al. 2021): M≈0.692 M⊕, R≈0.920 R⊕; intrări rotunjite M=0.69 M⊕, R=0.92 R⊕, a=0.029 AU. Rotația este ipotetic sincronă cu orbita (146.4 h), nu măsurată. Parametri asumați de scenariu (nemăsurați direct): fracție nucleu 0.33, v_vânt=600 km/s, n_p=2500 cm⁻³, F_XUV=120×Terra."
            ),
            spaceWeatherEngine.evaluateMagnetosphereAndShielding(
                planetName = "Proxima Centauri b (Habitable Zone M-Dwarf Flare Test — Scenariu)",
                hostStar = "Proxima Centauri (M5.5V)",
                semiMajorAxisAu = 0.0485,
                planetMassEarth = 1.07,
                planetRadiusEarth = 1.03,
                rotationPeriodHours = 268.5,
                coreMassFraction = 0.33,
                stellarWindVelocityKms = 550.0,
                stellarWindDensityProtonsCm3 = 1800.0,
                stellarXuvFluxEarthUnits = 85.0
            ).copy(
                assumedScenarioInputsNote = "Parametri observaționali (Anglada-Escudé 2016 / Faria 2022): M sin i ≈ 1.07 M⊕, a=0.0485 AU, P_orb=11.19 d. Modelul folosește M sin i drept proxy pentru masă, nu masă adevărată măsurată. Rotația sincronă (268.5 h) este asumată. Parametri de scenariu: R=1.03 R⊕, fracție nucleu 0.33, v_vânt=550 km/s, n_p=1800 cm⁻³, F_XUV=85×Terra."
            )
        )
    }

    /**
     * Strictly reflects peer-reviewed JWST detections only:
     * - K2-18 b: CH4 and CO2 detected (Madhusudhan et al. 2023, ApJ 956, L13). DMS remains disputed/unconfirmed; H2O not detected.
     * - TRAPPIST-1 e: No confirmed atmospheric molecular detections to date (JWST observations ongoing).
     */
    fun getCuratedBiosignatures(): List<BiosignatureAssessment> {
        val k2_18bMolecules = listOf(
            AtmosphericMolecule("CH4", "Methane (Madhusudhan et al. 2023; ~1% VMR ± ~0.7 dex)", 10000.0, 5.0, isBiosignatureCandidate = false, isTechnosignatureCandidate = false),
            AtmosphericMolecule("CO2", "Carbon Dioxide (Madhusudhan et al. 2023; ~1% VMR ± ~0.7 dex)", 10000.0, 3.0, isBiosignatureCandidate = false, isTechnosignatureCandidate = false)
        )

        return listOf(
            biosignatureEngine.evaluateBiosignatures(
                planetName = "K2-18 b (JWST NIRISS/NIRSpec • Madhusudhan et al. 2023)",
                hostStar = "K2-18 (M2.5V)",
                equilibriumTempK = 255.0,
                molecules = k2_18bMolecules
            ).copy(
                retrievalAssumptionsNote = "Retrieval spectral dependent de model (Madhusudhan et al. 2023, ApJL 956:L13): log10(X_CH4) ≈ -2.04 ± 0.65, log10(X_CO2) ≈ -1.75 ± 0.70 într-o atmosferă bogată în H2; abundențele de 10.000 ppm (~1%) sunt aproximări ilustrative cu incertitudini de ~0.7 dex (interpretarea Hycean vs. mini-Neptun rămâne dezbătută; DMS neconfirmat)."
            ),
            biosignatureEngine.evaluateBiosignatures(
                planetName = "TRAPPIST-1 e",
                hostStar = "TRAPPIST-1 (M8V)",
                equilibriumTempK = 251.0,
                molecules = emptyList()
            ).copy(
                retrievalAssumptionsNote = "Acest set local nu include măsurători moleculare pentru TRAPPIST-1 e."
            )
        )
    }

    /**
     * Published photometric context plus explicitly illustrative timing inputs.
     */
    fun getCuratedTechnosignatures(): List<TechnosignatureCandidate> {
        return listOf(
            biosignatureEngine.evaluateTechnosignatures(
                candidateName = "KIC 8462852 / Boyajian's Star (illustrative asymmetry timings)",
                hostStar = "KIC 8462852 (F3V)",
                ingressDurationHours = 18.4,
                egressDurationHours = 6.2,
                depthVariancePpm = 220000.0,
                cfcPollutionSigma = null
            ).copy(
                eventSegmentAndVarianceDefinition = "Duratele 18,4/6,2 h sunt ipoteze ilustrative, nu rezultate ale unei măsurători reverificate. Contextul observațional: complexul de scăderi Kepler Q16 (D1519–D1540, Boyajian et al. 2016, MNRAS 457:3988); valoarea 220.000 ppm (22%) reprezintă amplitudinea maximă vârf-la-bază a evenimentului D1519 (nu dispersia RMS globală a curbei de lumină)."
            )
        )
    }

    fun getCuratedDilutionRescues(): List<DilutionRescueCandidate> {
        return listOf(
            dilutionEngine.deblendCandidate(
                candidateName = "Illustrative two-star dilution scenario",
                ticId = "N/A",
                originalNasaStatus = "Scenario inputs, not an archive disposition",
                observedTransitDepthPpm = 780.0,
                targetStarMagGaia = 9.40,
                blendingStarMagGaia = 9.95,
                angularSeparationArcsec = 0.05,
                stellarRadiusSun = 1.05
            )
        )
    }

    suspend fun scanHarmonicTarget(tic: String, fits: com.synthesis.engine.xilon.TessFitsLightCurveEngine): List<HarmonicStitchCandidate> {
        val epochs = fits.findSectorDipEpochs(tic).sortedBy { it.second }
        return epochs.flatMapIndexed { i, first ->
            epochs.asSequence().drop(i + 1)
                .filter { second -> first.first != second.first && first.third != second.third && first.second < second.second }
                .mapNotNull { second ->
                    val provenance = "MAST FITS • " + listOf(first, second).joinToString(" | ") {
                        "S${it.first} BTJD ${it.second} ${it.third}"
                    } + ". Product coverage may be partial; no sensitivity-qualified alias exclusion or event identity."
                    harmonicStitcherEngine.stitchHarmonics(
                        candidateName = "TIC $tic — isolated dip pair (unconfirmed)",
                        ticId = tic, epoch1Btjd = first.second, sector1 = "Sector ${first.first}",
                        epoch2Btjd = second.second, sector2 = "Sector ${second.first}",
                        stellarMassSun = Double.NaN, stellarRadiusSun = Double.NaN, stellarTeffK = Double.NaN,
                        maxHarmonicK = 1, // Reference only. No timing page has been requested yet.
                        allowUnknownStellar = true,
                        observedRecipe = com.synthesis.domain.model.exoplanet.HarmonicObservedRecipe(first, second, epochs),
                    ).takeIf { it.observedRecipe != null }?.copy(preconfiguredWindowsNote = provenance)
                }.toList()
        }
    }

    fun getCuratedHarmonicStitches(): List<HarmonicStitchCandidate> {
        return listOf(
            harmonicStitcherEngine.stitchHarmonics(
                candidateName = "Illustrative multi-sector period example",
                ticId = "N/A",
                epoch1Btjd = 1683.15,
                sector1 = "s0014",
                epoch2Btjd = 2498.97,
                sector2 = "s0044",
                stellarMassSun = 1.04,
                stellarRadiusSun = 1.05,
                stellarTeffK = 5800.0,
                // Preconfigured example Northern CVZ TESS sector windows (not a live MAST FITS duty-cycle query)
                monitoredGaps = emptyList() // Illustrative windows must not exclude physical aliases.
            ).copy(
                coverageStatus = "PRECONFIGURED_EXAMPLE_WINDOWS_NOT_LIVE_MAST_COVERAGE",
                preconfiguredWindowsNote = "Epocile, proprietățile stelare și sectoarele afișate sunt intrări de scenariu, nu transite sau cadențe măsurate. Acoperirea FITS singură nu exclude o perioadă; este necesar un test de nedetecție cu sensibilitate demonstrată."
            )
        )
    }

    fun simulateClimate(
        planetName: String,
        insolation: Double,
        co2Bar: Double,
        pressureBar: Double
    ): ClimateSimulationResult {
        return climateEngine.simulateClimate(
            planetName = planetName,
            stellarInsolationSolar = insolation,
            co2LevelBar = co2Bar,
            surfacePressureBar = pressureBar
        )
    }

    fun getCuratedLiveTransits(nowMillis: Long = System.currentTimeMillis()): List<LiveTransitTarget> {
        return listOf(
            skyRadarEngine.computeNextTransit(
                candidateName = "TOI-700 e (Habitable Zone Terrestrial)",
                ticId = "150428135",
                constellation = "Dorado",
                rightAscension = "97.0957165",
                declination = "-65.5786149",
                apparentVisualMag = 13.151,
                periodDays = 27.80978,
                transitDurationHours = 2.777,
                epochBtjd = 2458964.8112 - 2457000.0,
                transitDepthPpm = null,
                nowMillis = nowMillis
            ).copy(
                ephemerisReferenceDate = "Gilbert et al. (2023), doi:10.3847/2041-8213/acb599 • NASA Exoplanet Archive PS",
                ephemerisUncertaintyNote = "P: +0.00046/−0.00040 d; T0: +0.0058/−0.0045 d. Static linear prediction; joint posterior/covariance not available.",
                isLiveEphemeris = false
            ),
            skyRadarEngine.computeNextTransit(
                candidateName = "TOI-1231 b (Temperate Sub-Neptune)",
                ticId = "447061717",
                constellation = "Vela",
                rightAscension = "156.7472600",
                declination = "-52.4678724",
                apparentVisualMag = 12.36,
                periodDays = 24.245586,
                transitDurationHours = 3.24,
                epochBtjd = 2458685.1163 - 2457000.0,
                transitDepthPpm = 0.492 * 10_000.0,
                nowMillis = nowMillis
            ).copy(
                ephemerisReferenceDate = "Burt et al. (2021), doi:10.3847/1538-3881/ac0432 • NASA Exoplanet Archive PS",
                ephemerisUncertaintyNote = "P: +0.000064/−0.000066 d; T0: +0.00048/−0.00049 d. Static linear prediction; joint posterior/covariance not available.",
                isLiveEphemeris = false
            ),
            skyRadarEngine.computeNextTransit(
                candidateName = "TOI-1895.01 (Long-Period TESS Candidate)",
                ticId = "384159646",
                constellation = "Octans",
                rightAscension = "243.7134590",
                declination = "-81.6805970",
                apparentVisualMag = null,
                periodDays = 748.0739416,
                transitDurationHours = 5.0652033,
                epochBtjd = null, // TOI table supplies BJD without an explicit TDB time scale.
                transitDepthPpm = 4627.3105593,
                nowMillis = nowMillis
            ).copy(
                ephemerisReferenceDate = "NASA Exoplanet Archive TOI 1895.01 • PC • rowupdate 2025-07-22",
                ephemerisUncertaintyNote = "Catalogue T0: 2459362.934319 BJD ±0.001513 d; P ±0.0011631 d. TDB is not explicit: no countdown or transit alert.",
                isLiveEphemeris = false
            )
        )
    }

    suspend fun runCustomDilutionDeblend(
        candidateName: String,
        ticId: String,
        status: String,
        depthPpm: Double,
        targetMag: Double,
        neighborMag: Double,
        sepArcsec: Double,
        radSun: Double
    ): DilutionRescueCandidate = withContext(Dispatchers.Default) {
        dilutionEngine.deblendCandidate(
            candidateName = candidateName,
            ticId = ticId,
            originalNasaStatus = status,
            observedTransitDepthPpm = depthPpm,
            targetStarMagGaia = targetMag,
            blendingStarMagGaia = neighborMag,
            angularSeparationArcsec = sepArcsec,
            stellarRadiusSun = radSun
        )
    }
}
