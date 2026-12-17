package com.synthesis.engine.exoplanet

import com.synthesis.domain.model.exoplanet.JwstTransmissionSpectrumResult
import com.synthesis.domain.model.exoplanet.SpectralBandPoint
import com.synthesis.engine.physics.AstrophysicsConstants
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.pow

/**
 * JWST Atmospheric Transmission Spectroscopy Forward Model
 *
 * Computes theoretical first-order transmission spectra and Kempton et al. (2018)
 * TSM/ESM observability metrics based on:
 * 1. Physical scale height H = k_B * T / (mu * g) and modulation 2*Rp*H/R*^2
 * 2. Thermochemical-regime opacity bands (CO/CH4 transition ~1000 K, H2O condensation ~250 K)
 * 3. Exact Planck blackbody ratio at 7.5 um for ESM.
 *
 * IMPORTANT: Outputs represent a theoretical forward model for observation planning,
 * not empirical JWST measurements.
 */
@Singleton
class JwstTransmissionSpectroscopyEngine @Inject constructor() {

    fun synthesizeJwstSpectrum(
        planetName: String,
        hostStar: String,
        planetRadiusEarth: Double,
        planetMassEarth: Double,
        stellarRadiusSun: Double,
        equilibriumTempK: Double,
        stellarTeffK: Double,
        jMagnitude: Double? = null,
        kMagnitude: Double? = null,
        hasPhotochemicalSo2: Boolean = false,
        assumedMeanMolecularWeightAmu: Double? = null
    ): JwstTransmissionSpectrumResult {
        require(planetRadiusEarth.isFinite() && planetRadiusEarth > 0.0) {
            "planetRadiusEarth must be finite and > 0 (got $planetRadiusEarth)"
        }
        require(planetMassEarth.isFinite() && planetMassEarth > 0.0) {
            "planetMassEarth must be finite and > 0 (got $planetMassEarth)"
        }
        require(stellarRadiusSun.isFinite() && stellarRadiusSun > 0.0) {
            "stellarRadiusSun must be finite and > 0 (got $stellarRadiusSun)"
        }
        require(equilibriumTempK.isFinite() && equilibriumTempK > 0.0) {
            "equilibriumTempK must be finite and > 0 (got $equilibriumTempK)"
        }
        require(stellarTeffK.isFinite() && stellarTeffK > 0.0) {
            "stellarTeffK must be finite and > 0 (got $stellarTeffK)"
        }
        if (jMagnitude != null) require(jMagnitude.isFinite()) { "jMagnitude must be finite" }
        if (kMagnitude != null) require(kMagnitude.isFinite()) { "kMagnitude must be finite" }
        if (assumedMeanMolecularWeightAmu != null) {
            require(assumedMeanMolecularWeightAmu.isFinite() && assumedMeanMolecularWeightAmu > 0.0) {
                "assumedMeanMolecularWeightAmu must be finite and > 0"
            }
        }

        val mPlanetKg = planetMassEarth * AstrophysicsConstants.M_EARTH_KG
        val rPlanetM = planetRadiusEarth * AstrophysicsConstants.R_EARTH_M
        val rStarM = stellarRadiusSun * AstrophysicsConstants.R_SUN_M

        // SYN-227: Reject physically impossible transit geometry (Rp >= R* => depth >= 1e6 ppm)
        require(rPlanetM < rStarM) {
            "Invalid transit geometry: planet radius (${planetRadiusEarth} R_Earth) >= stellar radius (${stellarRadiusSun} R_Sun)."
        }

        val gSurface = (AstrophysicsConstants.G_CONST * mPlanetKg) / rPlanetM.pow(2)

        // SYN-226: Scenario mean molecular weight mu (amu) exposed explicitly
        val muAmu = assumedMeanMolecularWeightAmu ?: when {
            planetRadiusEarth >= 3.0 -> 2.3 // H2 / He dominated scenario
            planetRadiusEarth >= 1.6 -> 6.0 // Volatile-enriched mini-Neptune scenario
            else -> 28.0 // Heavy N2 / CO2 secondary terrestrial scenario
        }
        val muKg = muAmu * AstrophysicsConstants.AMU_KG

        // Atmospheric scale height H = (k_B * T) / (mu * g)
        val scaleHeightM = (AstrophysicsConstants.K_BOLTZMANN * equilibriumTempK) / (muKg * gSurface)
        val scaleHeightKm = scaleHeightM / 1000.0

        // Geometric baseline transit depth: (R_p / R_*)^2
        val baselineDepthFraction = (rPlanetM / rStarM).pow(2)
        val baselineDepthPpm = baselineDepthFraction * 1_000_000.0

        // Modulation per scale height: delta_depth = (2 * R_p * H) / R_*^2
        val deltaDepthPerScaleHeightPpm = ((2.0 * rPlanetM * scaleHeightM) / rStarM.pow(2)) * 1_000_000.0

        // Lot 68 / SYN-229: Thin-atmosphere approximation 2*Rp*H/R*^2 degrades when H / Rp >= 0.10
        require(listOf(gSurface, scaleHeightM, baselineDepthPpm, deltaDepthPerScaleHeightPpm).all { it.isFinite() && it > 0.0 }) { "Atmospheric model exceeds numerical range" }
        val scaleHeightToRadiusRatio = scaleHeightM / rPlanetM
        val isThinApproxValid = scaleHeightToRadiusRatio < 0.10
        val thinWarning = if (!isThinApproxValid) {
            "ATENȚIE H/Rp=${String.format(Locale.US, "%.2f", scaleHeightToRadiusRatio)} (≥ 0.10): aproximația atmosferei subțiri (2·Rp·H/R*²) își pierde acuratețea pentru atmosfere foarte extinse."
        } else null

        // SYN-034, SYN-225: Explicit handling of missing J/K magnitudes (never silently present assumed J/K as observed)
        val hasMeasuredJ = jMagnitude != null
        val hasMeasuredK = kMagnitude != null
        val hasMeasuredMags = hasMeasuredJ && hasMeasuredK
        val effectiveJ = jMagnitude ?: 9.5
        val effectiveK = kMagnitude ?: 9.0

        // Transmission Spectroscopy Metric (TSM - Kempton et al. 2018)
        val scaleFactor = when {
            planetRadiusEarth < 1.5 -> 0.190
            planetRadiusEarth < 2.75 -> 1.26
            planetRadiusEarth < 4.0 -> 1.28
            else -> 1.15
        }
        val tsm = if (hasMeasuredJ) {
            scaleFactor * ((planetRadiusEarth.pow(3) * equilibriumTempK) / (planetMassEarth * stellarRadiusSun.pow(2))) *
                10.0.pow(-effectiveJ / 5.0)
        } else {
            Double.NaN
        }

        // Emission Spectroscopy Metric (ESM - Kempton et al. 2018)
        val dayTempK = 1.10 * equilibriumTempK
        val b75Planet = AstrophysicsConstants.planckSpectralRadiance(7.5e-6, dayTempK)
        val b75Star = AstrophysicsConstants.planckSpectralRadiance(7.5e-6, stellarTeffK)
        val esm = if (hasMeasuredK && b75Star > 0.0) {
            4.29e6 * (b75Planet / b75Star) * baselineDepthFraction * 10.0.pow(-effectiveK / 5.0)
        } else {
            Double.NaN
        }

        val jwstPriority = when {
            !hasMeasuredJ -> "INDISPONIBIL (magnitudine 2MASS J lipsă — furnizează J/K măsurate pentru TSM/ESM)"
            planetRadiusEarth < 1.5 && tsm >= 10.0 -> "★ TIER 1 TERRESTRIAL (indice screening TSM ≥ 10 — validare ETC/PandExo necesară)"
            tsm >= 90.0 -> "★ TIER 1 (indice screening TSM ≥ 90 — prioritate înaltă; nr. tranzite necesită ETC/PandExo)"
            tsm >= 40.0 -> "TIER 2 (indice screening TSM 40–90 — prioritate ridicată; simulare ETC/PandExo necesară)"
            tsm >= 15.0 -> "MODERAT (indice screening TSM 15–40 — necesită simulare instrumentală JWST ETC/PandExo)"
            else -> "SCĂZUT (amplitudine atmosferică de ordinul I redusă sau stea slabă)"
        }

        // Thermochemical equilibrium regime gates for forward opacity model
        val expectH2oVapor = equilibriumTempK >= 240.0 && equilibriumTempK <= 2800.0
        val expectCh4 = equilibriumTempK in 150.0..1100.0
        val expectCo = equilibriumTempK >= 950.0
        val expectCo2 = equilibriumTempK in 200.0..2200.0
        val expectSo2 = hasPhotochemicalSo2 && equilibriumTempK in 700.0..1800.0

        // Wavelength grid across NIRSpec (0.8 - 5.0 um) & MIRI (5.0 - 12.0 um)
        val wavelengths = doubleArrayOf(
            0.8, 1.1, 1.25, 1.4, 1.65, 1.9, 2.1, 2.3, 2.7, 3.0, 3.3, 3.8,
            4.05, 4.3, 4.67, 5.0, 6.3, 7.7, 8.5, 9.5, 10.5, 12.0
        )

        val modeledFeatures = mutableListOf<String>()
        val spectrumPoints = mutableListOf<SpectralBandPoint>()

        // Heuristic photon-noise scaling with stellar J magnitude relative to J = 9.5 reference (NOT JWST ETC/PandExo)
        val magNoiseFactor = 10.0.pow((effectiveJ - 9.5) / 5.0).coerceIn(0.3, 25.0)

        for (wl in wavelengths) {
            var nHeights = 0.0
            var absorbingMol: String? = null

            when {
                abs(wl - 2.7) < 0.12 && (expectH2oVapor || expectCo2) -> {
                    nHeights += if (expectH2oVapor && expectCo2) 3.6 else 2.4
                    absorbingMol = when {
                        expectH2oVapor && expectCo2 -> "H2O + CO2 (bandă modelată 2.7 µm)"
                        expectCo2 -> "CO2 (modelat 2.7 µm)"
                        else -> "H2O (modelat 2.7 µm)"
                    }
                    if (expectH2oVapor && !modeledFeatures.contains("H2O (model)")) modeledFeatures.add("H2O (model)")
                    if (expectCo2 && !modeledFeatures.contains("CO2 (model)")) modeledFeatures.add("CO2 (model)")
                }
                expectH2oVapor && (abs(wl - 1.4) < 0.1 || abs(wl - 1.9) < 0.1 || abs(wl - 6.3) < 0.3) -> {
                    nHeights += 2.8
                    absorbingMol = "H2O (modelat)"
                    if (!modeledFeatures.contains("H2O (model)")) modeledFeatures.add("H2O (model)")
                }
                expectCo2 && abs(wl - 4.3) < 0.15 -> {
                    nHeights += 4.2
                    absorbingMol = "CO2 (modelat 4.3 µm)"
                    if (!modeledFeatures.contains("CO2 (model)")) modeledFeatures.add("CO2 (model)")
                }
                expectSo2 && abs(wl - 4.05) < 0.08 -> {
                    nHeights += 3.0
                    absorbingMol = "SO2 (fotochimie UV modelată)"
                    if (!modeledFeatures.contains("SO2 (model)")) modeledFeatures.add("SO2 (model)")
                }
                expectCh4 && (abs(wl - 2.3) < 0.1 || abs(wl - 3.3) < 0.15 || abs(wl - 7.7) < 0.3) -> {
                    nHeights += 2.6
                    absorbingMol = "CH4 (modelat)"
                    if (!modeledFeatures.contains("CH4 (model)")) modeledFeatures.add("CH4 (model)")
                }
                expectCo && abs(wl - 4.67) < 0.1 -> {
                    nHeights += 2.4
                    absorbingMol = "CO (modelat 4.67 µm)"
                    if (!modeledFeatures.contains("CO (model)")) modeledFeatures.add("CO (model)")
                }
            }

            // Reject geometry outside the forward model rather than fabricating a saturated depth.
            val depth = baselineDepthPpm + nHeights * deltaDepthPerScaleHeightPpm
            require(depth.isFinite() && depth > 0.0 && depth < 1_000_000.0) { "Modeled transit depth outside physical domain" }
            val instError = ((12.0 + wl * 2.5) * magNoiseFactor).coerceAtLeast(10.0)

            spectrumPoints.add(
                SpectralBandPoint(
                    wavelengthMicrons = wl,
                    transitDepthPpm = depth,
                    absorbingMolecule = absorbingMol,
                    instrumentalErrorPpm = instError
                )
            )
        }

        val tsmStr = if (tsm.isFinite()) String.format(Locale.US, "%.1f", tsm) else "N/A (J lipsă)"
        val esmStr = if (esm.isFinite()) String.format(Locale.US, "%.1f", esm) else "N/A (K lipsă)"
        val noiseNote = if (hasMeasuredJ) {
            "Eroare euristică scalată din J=${String.format(Locale.US, "%.2f", effectiveJ)} (nu JWST ETC/PandExo)."
        } else {
            "Eroare euristică pe scenariu de referință J=9.5 (magnitudini J/K nemăsurate; nu JWST ETC/PandExo)."
        }
        val summary = "Model teoretic de transmisie JWST (scenariu de planificare, nu spectru măsurat): " +
            "H = ${String.format(Locale.US, "%.1f", scaleHeightKm)} km (μ scenariu = ${String.format(Locale.US, "%.1f", muAmu)} amu), " +
            "ΔD/H = ${String.format(Locale.US, "%.1f", deltaDepthPerScaleHeightPpm)} ppm, " +
            "TSM = $tsmStr, ESM = $esmStr. " +
            "Benzi modelate termochimic la ${equilibriumTempK.toInt()} K: ${modeledFeatures.ifEmpty { listOf("spectru plat / condensat") }.joinToString(", ")}. $noiseNote" +
            (thinWarning?.let { " $it" } ?: "")

        return JwstTransmissionSpectrumResult(
            planetName = planetName,
            hostStar = hostStar,
            equilibriumTempK = equilibriumTempK,
            surfaceGravityMs2 = gSurface,
            scaleHeightKm = scaleHeightKm,
            transmissionSpectroscopyMetric = tsm,
            emissionSpectroscopyMetric = esm,
            jwstFollowUpPriority = jwstPriority,
            detectedAbsorptionFeatures = emptyList(),
            spectrumPoints = spectrumPoints,
            photochemistryDetected = false,
            atmosphericSummary = summary,
            planetRadiusEarth = planetRadiusEarth,
            modeledAbsorptionFeatures = modeledFeatures,
            photochemistryModeled = expectSo2,
            assumedMeanMolecularWeightAmu = muAmu,
            hasMeasuredMagnitudes = hasMeasuredMags,
            isScenarioModel = true,
            instrumentalNoiseModelNote = noiseNote,
            scaleHeightToRadiusRatio = scaleHeightToRadiusRatio,
            isThinAtmosphereApproxValid = isThinApproxValid,
            thinAtmosphereWarning = thinWarning
        )
    }
}
