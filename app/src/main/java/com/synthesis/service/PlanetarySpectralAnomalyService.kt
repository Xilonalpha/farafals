package com.synthesis.service

import com.synthesis.data.remote.api.ExoplanetArchiveApi
import com.synthesis.data.repository.exoplanet.PublicSpectralDatasetRegistry
import com.synthesis.domain.model.exoplanet.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Service that compares retrieved planetary spectral data against a public dataset registry
 * (NASA Exoplanet Archive, space telescope published benchmarks, and theoretical chemical baselines)
 * to identify potential unique anomalies, novel biosignatures/technosignatures, and zero-prior discoveries.
 */
@Singleton
class PlanetarySpectralAnomalyService @Inject constructor(
    val registry: PublicSpectralDatasetRegistry,
    private val exoplanetArchiveApi: ExoplanetArchiveApi
) {

    /**
     * Compares a retrieved planetary spectrum against the public dataset registry.
     *
     * @param retrievedSpectrum The planetary spectrum to evaluate.
     * @param requestedBenchmarkId Optional specific benchmark ID to compare against. If null, the best matching baseline is auto-selected.
     * @return Comprehensive comparison report with statistical significance and detected anomalies.
     */
    fun compareAgainstPublicRegistry(
        retrievedSpectrum: RetrievedPlanetarySpectrum,
        requestedBenchmarkId: String? = null
    ): PublicRegistryComparisonResult {
        // 1. Determine published baseline benchmark (never fall back to a synthetic grid)
        val benchmark = if (requestedBenchmarkId != null) {
            registry.findBenchmarkById(requestedBenchmarkId)
        } else {
            registry.findBenchmarkByTargetName(retrievedSpectrum.targetName)
        }

        if (benchmark == null) {
            return PublicRegistryComparisonResult(
                comparisonId = "spec_cmp_${System.currentTimeMillis()}",
                retrievedTargetName = retrievedSpectrum.targetName,
                matchedBenchmarkId = null,
                matchedBenchmarkName = "Niciun spectru public compatibil",
                isTargetKnownInPublicRegistry = false,
                publicArchiveStatus = "Țintă fără spectru de referință public în registrul local — comparația cantitativă necesită selectarea explicită a unui benchmark public sau date din arhivele NASA/MAST.",
                reducedChiSquared = Double.NaN,
                degreesOfFreedom = 0,
                maxDeviationSigma = Double.NaN,
                totalDataPointsAnalyzed = 0,
                anomaliesCount = 0,
                identifiedAnomalies = emptyList(),
                noveltyIndexPercent = Double.NaN,
                scientificVerdict = "Comparație neefectuată: niciun spectru public compatibil selectat pentru ${retrievedSpectrum.targetName}.",
                followUpRecommendations = listOf(
                    "Selectează manual un benchmark JWST publicat din catalogul comparativ sau verifică disponibilitatea în NASA Exoplanet Archive TAP / MAST."
                ),
                comparisonPerformed = false,
                reducedChiSquaredNullable = null,
                maxDeviationSigmaNullable = null,
                noveltyIndexPercentNullable = null
            )
        }

        if (!benchmark.primaryTableVerified || retrievedSpectrum.dataOrigin != SpectralDataOrigin.OBSERVATION ||
            retrievedSpectrum.provenanceSource.isNullOrBlank() || retrievedSpectrum.observableType != benchmark.observableType ||
            retrievedSpectrum.observableUnit !in setOf("ppm", "ppm (Rp/R*)²")) {
            return PublicRegistryComparisonResult(
                comparisonId = "spec_cmp_${System.currentTimeMillis()}",
                retrievedTargetName = retrievedSpectrum.targetName,
                matchedBenchmarkId = benchmark.benchmarkId,
                matchedBenchmarkName = benchmark.targetName,
                isTargetKnownInPublicRegistry = registry.findBenchmarkByTargetName(retrievedSpectrum.targetName) != null,
                publicArchiveStatus = "Referință numerică sau observație nevalidată pentru analiză cantitativă.",
                reducedChiSquared = Double.NaN, degreesOfFreedom = 0, maxDeviationSigma = Double.NaN,
                totalDataPointsAnalyzed = 0, anomaliesCount = 0, identifiedAnomalies = emptyList(),
                noveltyIndexPercent = Double.NaN,
                scientificVerdict = "Comparație neefectuată: sunt necesare tabelul primar verificat și observații compatibile.",
                followUpRecommendations = listOf("Importă datele primare și incertitudinile documentate."),
                comparisonPerformed = false,
                comparabilityWarning = listOfNotNull(
                    if (!benchmark.primaryTableVerified) "Primary reference table not verified" else null,
                    if (retrievedSpectrum.dataOrigin != SpectralDataOrigin.OBSERVATION) "Input origin: ${retrievedSpectrum.dataOrigin.name}" else null,
                    if (retrievedSpectrum.provenanceSource.isNullOrBlank()) "Missing observation provenance" else null,
                    if (retrievedSpectrum.observableType != benchmark.observableType) "Incompatible observables: ${retrievedSpectrum.observableType.name} vs ${benchmark.observableType.name}" else null,
                    if (retrievedSpectrum.observableUnit !in setOf("ppm", "ppm (Rp/R*)²")) "Incompatible observable unit" else null
                ).joinToString("; ")
            )
        }

        val exactTargetBenchmark = registry.findBenchmarkByTargetName(retrievedSpectrum.targetName)
        val isTargetKnownInRegistry = exactTargetBenchmark != null
        val isSameTargetBenchmark = exactTargetBenchmark?.benchmarkId == benchmark.benchmarkId

        // SYN-103 / 564: Check target, observable-type, and provenance comparability
        val comparabilityNotes = mutableListOf<String>()
        if (!isSameTargetBenchmark) {
            comparabilityNotes.add(
                "Benchmark selectat (${benchmark.targetName}) aparține unui alt obiect decât ținta (${retrievedSpectrum.targetName}); reziduurile reflectă diferențe fizice/instrumentale, nu neapărat anomalii ale aceleiași planete."
            )
        }
        if (retrievedSpectrum.dataOrigin == SpectralDataOrigin.SYNTHETIC_MODEL) {
            comparabilityNotes.add(
                "Spectrul de intrare are proveniență SYNTHETIC_MODEL (simulare teoretică), nu observație telescopică directă."
            )
        }
        if (retrievedSpectrum.observableType != SpectralObservableType.UNKNOWN &&
            retrievedSpectrum.observableType != benchmark.observableType
        ) {
            comparabilityNotes.add(
                "Incompatibilitate de mărime fizică: spectrul de intrare este ${retrievedSpectrum.observableType.name} (${retrievedSpectrum.observableUnit}), iar benchmark-ul este ${benchmark.observableType.name}; comparația numerică directă nu este echivalentă fizic."
            )
        }

        val baselinePoints = benchmark.spectrumPoints.filter {
            it.wavelengthMicrons.isFinite() && it.wavelengthMicrons > 0.0 && it.fluxOrDepthPpm.isFinite() &&
                it.uncertaintyPpm.isFinite() && it.uncertaintyPpm > 0.0
        }
        val validObservedPoints = retrievedSpectrum.spectralPoints.filter {
            it.wavelengthMicrons.isFinite() && it.wavelengthMicrons > 0.0 && it.fluxOrDepthPpm.isFinite() &&
                it.uncertaintyPpm.isFinite() && it.uncertaintyPpm > 0.0
        }

        if (validObservedPoints.isEmpty() || baselinePoints.isEmpty()) {
            return PublicRegistryComparisonResult(
                comparisonId = "spec_cmp_${System.currentTimeMillis()}",
                retrievedTargetName = retrievedSpectrum.targetName,
                matchedBenchmarkId = benchmark.benchmarkId,
                matchedBenchmarkName = benchmark.targetName,
                isTargetKnownInPublicRegistry = isTargetKnownInRegistry,
                publicArchiveStatus = "Date spectrale insuficiente sau incertitudini nevalide (<= 0 / NaN).",
                reducedChiSquared = Double.NaN,
                degreesOfFreedom = 0,
                maxDeviationSigma = Double.NaN,
                totalDataPointsAnalyzed = 0,
                anomaliesCount = 0,
                identifiedAnomalies = emptyList(),
                noveltyIndexPercent = Double.NaN,
                scientificVerdict = "Comparație imposibilă: punctele spectrale trebuie să aibă lungimi de undă, adâncimi și incertitudini strict pozitive finite.",
                followUpRecommendations = listOf("Furnizează incertitudini fotometrice strict pozitive (> 0 ppm) și puncte finite."),
                comparisonPerformed = false,
                reducedChiSquaredNullable = null,
                maxDeviationSigmaNullable = null,
                noveltyIndexPercentNullable = null,
                comparabilityWarning = comparabilityNotes.joinToString(" ").ifBlank { null }
            )
        }

        // Pair every observed point with closest/interpolated baseline point in overlapping wavelength band FIRST (SYN-095, SYN-098)
        val matchedPairs = validObservedPoints.mapNotNull { obs ->
            val base = findInterpolatedBaselinePoint(obs.wavelengthMicrons, baselinePoints) ?: return@mapNotNull null
            obs to base
        }

        // Check spectral resolution mismatch if both points carry valid instrumental resolution metadata and differ by > 10x (SYN-095, SYN-103, 563)
        val hasResolutionMismatch = matchedPairs.any { (obs, base) ->
            val obsR = obs.resolutionR
            val baseR = base.resolutionR
            obsR != null && baseR != null && obsR.isFinite() && baseR.isFinite() && obsR > 0.0 && baseR > 0.0 &&
                (maxOf(obsR, baseR) / minOf(obsR, baseR) > 10.0)
        }
        if (hasResolutionMismatch) {
            comparabilityNotes.add("Diferență de rezoluție spectrală >10x între observație și referință; compararea directă a benzilor înguste este aproximativă.")
        }

        if (matchedPairs.isEmpty()) {
            return PublicRegistryComparisonResult(
                comparisonId = "spec_cmp_${System.currentTimeMillis()}",
                retrievedTargetName = retrievedSpectrum.targetName,
                matchedBenchmarkId = benchmark.benchmarkId,
                matchedBenchmarkName = benchmark.targetName,
                isTargetKnownInPublicRegistry = isTargetKnownInRegistry,
                publicArchiveStatus = "Fără suprapunere de lungimi de undă cu benchmark-ul ${benchmark.targetName}.",
                reducedChiSquared = Double.NaN,
                degreesOfFreedom = 0,
                maxDeviationSigma = Double.NaN,
                totalDataPointsAnalyzed = 0,
                anomaliesCount = 0,
                identifiedAnomalies = emptyList(),
                noveltyIndexPercent = Double.NaN,
                scientificVerdict = "Comparație neefectuată: nicio suprapunere spectrală în banda benchmark-ului ${benchmark.targetName}.",
                followUpRecommendations = listOf("Selectează un benchmark cu domeniu spectral compatibil."),
                comparisonPerformed = false,
                reducedChiSquaredNullable = null,
                maxDeviationSigmaNullable = null,
                noveltyIndexPercentNullable = null,
                comparabilityWarning = comparabilityNotes.joinToString(" ").ifBlank { null }
            )
        }

        // SYN-098: Compute continuum offset strictly on the OVERLAPPING matched pairs & propagate median uncertainty
        val applyContinuumOffset = !isSameTargetBenchmark
        val (continuumOffset, continuumOffsetSigma) = if (applyContinuumOffset) {
            val rawDiffs = matchedPairs.map { (obs, base) -> obs.fluxOrDepthPpm - base.fluxOrDepthPpm }.sorted()
            val med = medianOfSorted(rawDiffs)
            val absDevs = rawDiffs.map { abs(it - med) }.sorted()
            val madSigma = 1.4826 * medianOfSorted(absDevs)
            // Asymptotic standard error of median: sqrt(pi/2) * sigma / sqrt(N) ≈ 1.2533 * sigma / sqrt(N)
            val seMed = if (rawDiffs.size >= 2) 1.253314 * madSigma / sqrt(rawDiffs.size.toDouble()) else 0.0
            med to seMed
        } else {
            0.0 to 0.0
        }

        val validComparisonsCount = matchedPairs.size
        // SYN-100: Multiple-testing Bonferroni-adjusted local sigma threshold for N compared bands (alpha_global = 0.01)
        val bonferroniThresholdSigma = computeBonferroniSigmaThreshold(validComparisonsCount, globalAlpha = 0.01)

        val anomalies = mutableListOf<SpectralAnomaly>()
        var sumChiSquared = 0.0
        var maxSigma = 0.0

        for ((obsPoint, matchingBaselinePoint) in matchedPairs) {
            val observedVal = obsPoint.fluxOrDepthPpm
            val expectedVal = matchingBaselinePoint.fluxOrDepthPpm + continuumOffset
            val residual = observedVal - expectedVal

            // SYN-099: Strict positive uncertainty propagation (no negative squaring, no arbitrary 1 ppm clamp)
            val combVariance = obsPoint.uncertaintyPpm.pow(2) +
                matchingBaselinePoint.uncertaintyPpm.pow(2) +
                continuumOffsetSigma.pow(2)
            val combError = sqrt(combVariance)

            val sigma = abs(residual) / combError
            if (sigma > maxSigma) {
                maxSigma = sigma
            }

            sumChiSquared += sigma.pow(2)

            // 3. Classify potential spectral anomalies strictly from tagged bands in input/reference data (no invented ppm/sigma)
            val observedTag = obsPoint.candidateMolecule?.takeIf { it.isNotBlank() }
            val referenceTag = matchingBaselinePoint.candidateMolecule?.takeIf { it.isNotBlank() }
            val molecularLabels = listOfNotNull(observedTag, referenceTag).distinct()
            val wasAlreadyVerifiedInBenchmark = benchmark.verifiedMolecules.any { verified ->
                observedTag?.contains(verified, ignoreCase = true) == true
            }

            if (sigma >= 2.5) {
                val noveltyLevel = when {
                    sigma >= maxOf(5.0, bonferroniThresholdSigma + 1.0) -> AnomalyNoveltyLevel.BREAKTHROUGH_CANDIDATE
                    sigma >= maxOf(3.5, bonferroniThresholdSigma) -> AnomalyNoveltyLevel.HIGH_SIGNIFICANCE
                    else -> AnomalyNoveltyLevel.MODERATE_DEVIATION
                }
                val bonfNote = " [prag global Bonferroni(${validComparisonsCount} benzi, α=0.01) = ${bonferroniThresholdSigma.format(2)}σ]"

                when {
                    // Tagged molecular band not in reference benchmark
                    observedTag != null && residual > 0 && !wasAlreadyVerifiedInBenchmark -> {
                        anomalies.add(
                            SpectralAnomaly(
                                id = "anom_${obsPoint.wavelengthMicrons}_mol_${UUID.randomUUID().toString().take(6)}",
                                anomalyType = SpectralAnomalyType.UNPRECEDENTED_MOLECULAR_BAND,
                                wavelengthMicrons = obsPoint.wavelengthMicrons,
                                observedValuePpm = observedVal,
                                registryExpectedValuePpm = expectedVal,
                                residualDeviationPpm = residual,
                                statisticalSignificanceSigma = sigma,
                                candidateMoleculesOrMechanism = listOf(observedTag),
                                description = "Deviație locală la ${obsPoint.wavelengthMicrons} μm pentru banda etichetată $observedTag (${sigma.format(1)}σ față de referința ${benchmark.targetName}).$bonfNote",
                                noveltyLevel = noveltyLevel
                            )
                        )
                    }

                    // Metastable Helium / Exosphere escape depth surge (e.g. at 1.083 um)
                    abs(obsPoint.wavelengthMicrons - 1.083) < 0.05 && residual > 200.0 -> {
                        anomalies.add(
                            SpectralAnomaly(
                                id = "anom_${obsPoint.wavelengthMicrons}_he_escape_${UUID.randomUUID().toString().take(6)}",
                                anomalyType = SpectralAnomalyType.ANOMALOUS_DEPTH_SURGE,
                                wavelengthMicrons = obsPoint.wavelengthMicrons,
                                observedValuePpm = observedVal,
                                registryExpectedValuePpm = expectedVal,
                                residualDeviationPpm = residual,
                                statisticalSignificanceSigma = sigma,
                                candidateMoleculesOrMechanism = listOf("He I (1.083 μm triplet)", "Ipoteză evadare atmosferică"),
                                description = "Surplus de adâncime (+${residual.toInt()} ppm, ${sigma.format(1)}σ local) la linia He I 1.083 μm.$bonfNote",
                                noveltyLevel = noveltyLevel
                            )
                        )
                    }

                    // Water Depletion Anomaly
                    (abs(obsPoint.wavelengthMicrons - 1.4) < 0.1 || abs(obsPoint.wavelengthMicrons - 2.7) < 0.15) && residual < -150.0 -> {
                        anomalies.add(
                            SpectralAnomaly(
                                id = "anom_${obsPoint.wavelengthMicrons}_h2o_deplet_${UUID.randomUUID().toString().take(6)}",
                                anomalyType = SpectralAnomalyType.UNEXPECTED_WATER_DEPLETION,
                                wavelengthMicrons = obsPoint.wavelengthMicrons,
                                observedValuePpm = observedVal,
                                registryExpectedValuePpm = expectedVal,
                                residualDeviationPpm = residual,
                                statisticalSignificanceSigma = sigma,
                                candidateMoleculesOrMechanism = listOf("Atenuare bandă H2O / Nori / Condensare"),
                                description = "Atenuare de ${abs(residual).toInt()} ppm (${sigma.format(1)}σ local) sub nivelul de referință la ${obsPoint.wavelengthMicrons} μm.$bonfNote",
                                noveltyLevel = noveltyLevel
                            )
                        )
                    }

                    // Super-Rayleigh scattering slope in optical blue
                    obsPoint.wavelengthMicrons < 0.9 && residual > 250.0 -> {
                        anomalies.add(
                            SpectralAnomaly(
                                id = "anom_${obsPoint.wavelengthMicrons}_rayleigh_${UUID.randomUUID().toString().take(6)}",
                                anomalyType = SpectralAnomalyType.SUPER_RAYLEIGH_SCATTERING_SLOPE,
                                wavelengthMicrons = obsPoint.wavelengthMicrons,
                                observedValuePpm = observedVal,
                                registryExpectedValuePpm = expectedVal,
                                residualDeviationPpm = residual,
                                statisticalSignificanceSigma = sigma,
                                candidateMoleculesOrMechanism = listOf("Împrăștiere Aerosoli / Pete Stelare"),
                                description = "Pantă ridicată în domeniul optic albastru (+${residual.toInt()} ppm, ${sigma.format(1)}σ local la ${obsPoint.wavelengthMicrons} μm).$bonfNote",
                                noveltyLevel = noveltyLevel
                            )
                        )
                    }

                    // General significant residual deviation
                    sigma >= maxOf(3.5, bonferroniThresholdSigma) -> {
                        val carrierDesc = if (molecularLabels.isNotEmpty()) molecularLabels.joinToString(", ") else "Continuum / Neetichetat"
                        anomalies.add(
                            SpectralAnomaly(
                                id = "anom_${obsPoint.wavelengthMicrons}_gen_${UUID.randomUUID().toString().take(6)}",
                                anomalyType = if (isSameTargetBenchmark) SpectralAnomalyType.TEMPORAL_ATMOSPHERIC_VARIABILITY else SpectralAnomalyType.UNPRECEDENTED_MOLECULAR_BAND,
                                wavelengthMicrons = obsPoint.wavelengthMicrons,
                                observedValuePpm = observedVal,
                                registryExpectedValuePpm = expectedVal,
                                residualDeviationPpm = residual,
                                statisticalSignificanceSigma = sigma,
                                candidateMoleculesOrMechanism = molecularLabels.ifEmpty { listOf("Neetichetat") },
                                description = "Deviație spectrală locală de ${sigma.format(1)}σ față de referința ${benchmark.targetName} ($carrierDesc).$bonfNote",
                                noveltyLevel = noveltyLevel
                            )
                        )
                    }
                }
            }
        }

        // SYN-101: Do NOT inject a synthetic ZERO_PRIOR_ARCHIVE_TARGET anomaly with expected=0, residual=0;
        // absence from the local registry is tracked strictly in isTargetKnownInPublicRegistry & publicArchiveStatus.

        // SYN-097: Exact degrees of freedom = N - p (p = 1 if continuumOffset fitted, else 0); NaN if dof <= 0
        val fittedParamsCount = if (applyContinuumOffset) 1 else 0
        val degreesOfFreedom = (validComparisonsCount - fittedParamsCount).coerceAtLeast(0)
        val reducedChiSquared = if (degreesOfFreedom > 0) (sumChiSquared / degreesOfFreedom) else Double.NaN

        // 4. Calculate Heuristic Screening Novelty Index (0.0 to 100.0; NOT discovery probability — SYN-102)
        val noveltyIndex = calculateNoveltyIndex(
            validComparisonsCount = validComparisonsCount,
            maxSigma = maxSigma,
            anomalies = anomalies,
            reducedChiSq = if (reducedChiSquared.isFinite()) reducedChiSquared else 0.0
        )

        // 5. Generate Scientific Verdict & Follow-Up Protocols
        val (verdict, recommendations) = buildVerdictAndRecommendations(
            targetName = retrievedSpectrum.targetName,
            isTargetKnown = isTargetKnownInRegistry,
            benchmark = benchmark,
            maxSigma = maxSigma,
            bonferroniSigma = bonferroniThresholdSigma,
            anomalies = anomalies,
            noveltyIndex = noveltyIndex
        )

        val publicArchiveStatus = if (isSameTargetBenchmark) {
            "Înregistrat în Arhiva Publică Locală (Comparat cu ${benchmark.targetName} - ${benchmark.facilityOrPaper})"
        } else {
            "Țintă fără spectru propriu în registrul local (Comparat orientativ cu ${benchmark.targetName}, offset continuum = ${continuumOffset.format(1)} ± ${continuumOffsetSigma.format(1)} ppm)"
        }

        return PublicRegistryComparisonResult(
            comparisonId = "spec_cmp_${System.currentTimeMillis()}",
            retrievedTargetName = retrievedSpectrum.targetName,
            matchedBenchmarkId = benchmark.benchmarkId,
            matchedBenchmarkName = benchmark.targetName,
            isTargetKnownInPublicRegistry = isTargetKnownInRegistry,
            publicArchiveStatus = publicArchiveStatus,
            reducedChiSquared = reducedChiSquared,
            degreesOfFreedom = degreesOfFreedom,
            maxDeviationSigma = maxSigma,
            totalDataPointsAnalyzed = validComparisonsCount,
            anomaliesCount = anomalies.size,
            identifiedAnomalies = anomalies,
            noveltyIndexPercent = noveltyIndex,
            scientificVerdict = verdict,
            followUpRecommendations = recommendations,
            comparisonPerformed = true,
            reducedChiSquaredNullable = reducedChiSquared.takeIf { it.isFinite() },
            maxDeviationSigmaNullable = maxSigma.takeIf { it.isFinite() },
            noveltyIndexPercentNullable = noveltyIndex.takeIf { it.isFinite() },
            bonferroniAdjustedSigmaThreshold = bonferroniThresholdSigma,
            comparabilityWarning = comparabilityNotes.joinToString(" ").ifBlank { null },
            noveltyIndexIsHeuristic = true,
            continuumOffsetPpm = continuumOffset,
            continuumOffsetUncertaintyPpm = continuumOffsetSigma
        )
    }

    /**
     * Interrogates NASA Exoplanet Archive TAP API to determine if any peer-reviewed
     * transmission spectroscopy or confirmed planetary parameters exist for this target.
     */
    suspend fun queryNasaArchiveForTarget(targetIdentifier: String): PublicArchiveDispositionInfo = withContext(Dispatchers.IO) {
        try {
            val name = targetIdentifier.trim()
            require(name.isNotEmpty() && name.length <= 200 && name.none { it.isISOControl() })
            val cleanName = name.replace("'", "''")
            val adql = "SELECT pl_name, hostname, disc_facility FROM pscomppars WHERE pl_name = '$cleanName' OR hostname = '$cleanName'"
            val results = exoplanetArchiveApi.queryConfirmedTable(adql)

            if (results.isNotEmpty()) {
                val first = results.first()
                val localBenchmark = registry.findBenchmarkByTargetName(targetIdentifier)
                PublicArchiveDispositionInfo(
                    targetIdentifier = targetIdentifier,
                    isPresentInNasaArchive = true,
                    archiveQuerySucceeded = true,
                    confirmedPlanetsCount = results.size,
                    publishedSpectraCount = 0,
                    discoveryFacility = first.discFacility,
                    hasPublishedTransmissionSpectra = false,
                    archiveNotes = if (localBenchmark != null) {
                        "Sistemul este indexat în catalogul confirmat NASA NExScI (${results.size} planete confirmate) și are o referință bibliografică locală (${localBenchmark.facilityOrPaper}); numărul spectrelor publicate nu a fost interogat."
                    } else {
                        "Sistemul este indexat în catalogul confirmat NASA NExScI (${results.size} planete confirmate); niciun spectru de transmisie comparativ indexat în registrul local."
                    }
                )
            } else {
                PublicArchiveDispositionInfo(
                    targetIdentifier = targetIdentifier,
                    isPresentInNasaArchive = false,
                    archiveQuerySucceeded = true,
                    confirmedPlanetsCount = 0,
                    publishedSpectraCount = 0,
                    discoveryFacility = null,
                    hasPublishedTransmissionSpectra = false,
                    archiveNotes = "Zero înregistrări găsite în tabelul planetelor confirmate NASA. Această interogare nu stabilește statutul spectroscopic."
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val localBenchmark = registry.findBenchmarkByTargetName(targetIdentifier)
            PublicArchiveDispositionInfo(
                targetIdentifier = targetIdentifier,
                isPresentInNasaArchive = false,
                confirmedPlanetsCount = 0,
                publishedSpectraCount = 0,
                discoveryFacility = localBenchmark?.facilityOrPaper,
                hasPublishedTransmissionSpectra = false,
                archiveNotes = if (localBenchmark != null) {
                    "Eroare rețea NASA TAP (${e.localizedMessage ?: "offline"}). Există referință locală JWST (${localBenchmark.facilityOrPaper}), dar statusul NASA Archive nu a putut fi verificat live."
                } else {
                    "Eroare rețea la interogarea NASA Exoplanet Archive TAP (${e.localizedMessage ?: "offline"}). Verificarea live nu a fost posibilă."
                }
            )
        }
    }

    // --- Private Helper Methods ---

    private fun medianOfSorted(sorted: List<Double>): Double {
        if (sorted.isEmpty()) return 0.0
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else 0.5 * (sorted[mid - 1] + sorted[mid])
    }

    /**
     * SYN-100: Computes the two-sided Bonferroni-adjusted normal Z threshold for N independent
     * spectral band tests at global family-wise error rate `globalAlpha`:
     *   p_local = globalAlpha / (2 * N) -> z ≈ inverseNormalCdf(1 - p_local) (Abramowitz & Stegun 26.2.23).
     */
    private fun computeBonferroniSigmaThreshold(numTests: Int, globalAlpha: Double = 0.01): Double {
        val n = numTests.coerceAtLeast(1)
        val tailProb = (globalAlpha / (2.0 * n)).coerceIn(1e-12, 0.25)
        val t = sqrt(-2.0 * kotlin.math.ln(tailProb))
        val c0 = 2.515517
        val c1 = 0.802853
        val c2 = 0.010328
        val d1 = 1.432788
        val d2 = 0.189269
        val d3 = 0.001308
        return t - (c0 + c1 * t + c2 * t * t) / (1.0 + d1 * t + d2 * t * t + d3 * t * t * t)
    }

    private fun findInterpolatedBaselinePoint(
        wavelength: Double,
        baselinePoints: List<SpectralDataPoint>
    ): SpectralDataPoint? {
        if (baselinePoints.isEmpty()) return null
        // SYN-095: Pick the CLOSEST baseline point within 0.08 um, NOT firstOrNull
        val closeMatch = baselinePoints
            .filter { abs(it.wavelengthMicrons - wavelength) <= 0.08 }
            .minByOrNull { abs(it.wavelengthMicrons - wavelength) }
        if (closeMatch != null) return closeMatch

        // Interpolate strictly between two surrounding points; never extrapolate out-of-band wavelengths
        val sorted = baselinePoints.sortedBy { it.wavelengthMicrons }
        val minWl = sorted.first().wavelengthMicrons
        val maxWl = sorted.last().wavelengthMicrons
        if (wavelength < minWl - 0.08 || wavelength > maxWl + 0.08) return null

        val lower = sorted.lastOrNull { it.wavelengthMicrons <= wavelength }
        val upper = sorted.firstOrNull { it.wavelengthMicrons >= wavelength }

        return when {
            lower != null && upper != null && lower != upper -> {
                val ratio = (wavelength - lower.wavelengthMicrons) / (upper.wavelengthMicrons - lower.wavelengthMicrons)
                val interpFlux = lower.fluxOrDepthPpm + ratio * (upper.fluxOrDepthPpm - lower.fluxOrDepthPpm)
                // SYN-096: Exact variance propagation for linear interpolation of independent errors:
                //   sigma_interp = sqrt((1 - r)^2 * s1^2 + r^2 * s2^2)
                val interpError = sqrt(
                    ((1.0 - ratio) * lower.uncertaintyPpm).pow(2) +
                        (ratio * upper.uncertaintyPpm).pow(2)
                )
                val interpResolution = if (lower.resolutionR != null && upper.resolutionR != null) {
                    minOf(lower.resolutionR, upper.resolutionR)
                } else {
                    null
                }
                SpectralDataPoint(
                    wavelengthMicrons = wavelength,
                    fluxOrDepthPpm = interpFlux,
                    uncertaintyPpm = interpError,
                    resolutionR = interpResolution
                )
            }
            lower != null && abs(wavelength - lower.wavelengthMicrons) <= 0.08 -> lower
            upper != null && abs(upper.wavelengthMicrons - wavelength) <= 0.08 -> upper
            else -> null
        }
    }

    private fun calculateNoveltyIndex(
        validComparisonsCount: Int,
        maxSigma: Double,
        anomalies: List<SpectralAnomaly>,
        reducedChiSq: Double
    ): Double {
        if (validComparisonsCount <= 0 || maxSigma < 1.5) return 0.0

        var score = 0.0

        // Local registry coverage is not evidence of novelty. No coverage bonus.

        // 2. Statistical peak significance: up to 40 points
        val sigmaScore = ((maxSigma - 1.5) / 4.5).coerceIn(0.0, 1.0) * 40.0
        score += sigmaScore

        // 3. Presence of exotic biosignature / technosignature bands: up to 25 points
        val hasExoticBand = anomalies.any {
            it.anomalyType == SpectralAnomalyType.UNPRECEDENTED_MOLECULAR_BAND ||
                    it.anomalyType == SpectralAnomalyType.ANOMALOUS_DEPTH_SURGE
        }
        if (hasExoticBand) {
            score += 25.0
        }

        // 4. Residual deviation spread: up to 10 points
        if (reducedChiSq > 2.5) {
            score += 10.0
        } else if (reducedChiSq > 1.5) {
            score += 5.0
        }

        return score.coerceIn(0.0, 100.0)
    }

    private fun buildVerdictAndRecommendations(
        targetName: String,
        isTargetKnown: Boolean,
        benchmark: RegisteredSpectralBenchmark,
        maxSigma: Double,
        bonferroniSigma: Double,
        anomalies: List<SpectralAnomaly>,
        noveltyIndex: Double
    ): Pair<String, List<String>> {
        val recommendations = mutableListOf<String>()
        val passesGlobalBonf = maxSigma >= bonferroniSigma

        val verdict = when {
            noveltyIndex >= 60.0 && passesGlobalBonf -> {
                recommendations.add("Prioritate de screening ridicată: verifică datele primare MAST și propune analiză detaliată cu matrice completă de covarianță.")
                recommendations.add("Efectuează validare prin spectrograf de înaltă rezoluție (VLT CRIRES+ / ESPRESSO) pentru confirmarea liniilor înguste.")
                recommendations.add("Verifică activitatea magnetică a stelei gazdă (efectul TLSE / pete stelare neocultate).")
                "CANDIDAT ANOMALIE SPECTRALĂ (Indice euristic screening: ${noveltyIndex.format(1)}/100 — nu probabilitate de descoperire): Deviație maximă ${maxSigma.format(1)}σ (prag Bonferroni ${bonferroniSigma.format(2)}σ) față de ${benchmark.targetName}."
            }

            passesGlobalBonf -> {
                recommendations.add("Verifică posibile interferențe instrumentale, rezoluția spectrală și erori sistematice pe detector.")
                recommendations.add("Compară cu modelele radiative non-LTE și tabelele primare din literatura de specialitate.")
                "DEVIAȚIE SPECTRALĂ SEMNIFICATIVĂ (Indice euristic: ${noveltyIndex.format(1)}/100; max ${maxSigma.format(1)}σ, prag Bonferroni ${bonferroniSigma.format(2)}σ) față de referința ${benchmark.targetName}."
            }

            noveltyIndex >= 25.0 -> {
                recommendations.add("Datele sunt compatibile cu variații statistice moderate sau diferențe de calibrare.")
                recommendations.add("Recomandat rafinarea barelor de eroare și comparația pe date primare nebinate.")
                "DEVIAȚIE STATISTICĂ MODERATĂ (Indice euristic: ${noveltyIndex.format(1)}/100; max ${maxSigma.format(1)}σ)."
            }

            else -> {
                recommendations.add("Răspunsul spectral este în concordanță cu referința comparată (${benchmark.targetName}).")
                "PRAG GLOBAL NEDEPĂȘIT: max ${maxSigma.format(1)}σ; prag Bonferroni ${bonferroniSigma.format(2)}σ. Aceasta nu demonstrează echivalența spectrelor."
            }
        }

        return Pair(verdict, recommendations)
    }

    private fun Double.format(digits: Int): String = String.format(java.util.Locale.US, "%.${digits}f", this)
}
