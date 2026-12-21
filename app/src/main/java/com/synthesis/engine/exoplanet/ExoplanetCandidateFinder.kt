package com.synthesis.engine.exoplanet

import com.synthesis.data.remote.dto.*
import com.synthesis.data.repository.exoplanet.archivePositive
import com.synthesis.data.repository.exoplanet.mapNasaConfirmed
import com.synthesis.data.repository.exoplanet.mapNasaToi
import com.synthesis.domain.model.*
import com.synthesis.engine.physics.AstrophysicsConstants
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Internal, source-specific catalog triage. The depth, brightness, radius and
 * backlog weights are not SNR, calibration, or a comparable scientific score.
 * Archive presentation must use domain archive evidence helpers rather than
 * interpreting these weights or the legacy morphology notes as probabilities.
 */
@Singleton
class ExoplanetCandidateFinder @Inject constructor() {

    // 1. TESS Catalog Ranking
    fun rankCandidates(raw: List<TessObjectOfInterestDto>): List<ExoplanetCandidate> {
        return raw.mapNotNull { dto -> toTessCandidate(dto) }
            .sortedByDescending { it.worthInvestigatingScore }
    }

    // 2. Kepler KOI Catalog Ranking (including unvetted candidates)
    fun rankKeplerCandidates(raw: List<KeplerKoiDto>): List<ExoplanetCandidate> {
        return raw.mapNotNull { dto -> toKeplerCandidate(dto) }
            .sortedByDescending { it.worthInvestigatingScore }
    }

    // 3. K2 Candidates Ranking
    fun rankK2Candidates(raw: List<K2CandidateDto>): List<ExoplanetCandidate> {
        return raw.mapNotNull { dto -> toK2Candidate(dto) }
            .sortedByDescending { it.worthInvestigatingScore }
    }

    // 4. Confirmed Planets Benchmark (for scientific comparison)
    fun transformConfirmedPlanets(raw: List<ConfirmedExoplanetDto>): List<ExoplanetCandidate> {
        return raw.mapNotNull { dto -> toConfirmedPlanet(dto) }
            .sortedByDescending { it.earthSimilarityIndex ?: 0f }
    }

    private fun toTessCandidate(dto: TessObjectOfInterestDto): ExoplanetCandidate? {
        val archived = mapNasaToi(dto, null) ?: return null
        val disposition = archived.disposition
        val reasoning = mutableListOf<String>()
        var score = 0f
        var weightSum = 0f

        // Signal quality (SYN-335/336/337: keep completeness separate from weighted average; avoid SNR/spectroscopy overclaims)
        validPpm(dto.plTranDep)?.let { depth ->
            val depthScore = (depth / 5000.0).coerceIn(0.0, 1.0).toFloat()
            score += depthScore * 0.3f; weightSum += 0.3f
            if (depthScore > 0.5f) reasoning.add("Deep transit depth (${depth.toInt()} ppm) — actual SNR depends on host brightness and noise floor")
        }
        dto.stTmag?.takeIf { it.isFinite() }?.let { mag ->
            val brightnessScore = ((14.0 - mag) / 8.0).coerceIn(0.0, 1.0).toFloat()
            score += brightnessScore * 0.2f; weightSum += 0.2f
            if (brightnessScore > 0.6f) reasoning.add("Bright host star (Tmag ${String.format(Locale.US, "%.1f", mag)}) — preliminary; spectroscopic feasibility requires IR magnitude and atmospheric scale height")
        }

        // Physical plausibility
        dto.plRadE?.takeIf { it.isFinite() && it > 0.0 }?.let { radius ->
            val plausibility = when {
                radius in 0.5..4.0 -> 1.0f
                radius in 4.0..15.0 -> 0.7f
                radius > 15.0 -> 0.2f
                else -> 0.4f
            }
            score += plausibility * 0.25f; weightSum += 0.25f
            if (radius in 0.5..2.0) reasoning.add("Radius (${String.format(Locale.US, "%.2f", radius)} R⊕) is a size estimate; composition undetermined")
            if (radius > 15.0) reasoning.add("Large fitted radius (>15 R⊕); verify the stellar radius and dilution. Size alone does not classify the signal.")
        }


        // Habitable Zone / Temperate Bonus (SYN-340: Teff-dependent Kopparapu HZ limits)
        val inHz = archived.isInHabitableZone
        val esi = archived.earthSimilarityIndex

        if (inHz) {
            score += 0.15f; weightSum += 0.15f
            reasoning.add("Within the optimistic insolation screening bounds; habitability is untested")
        }
        esi?.let {
            if (it >= 0.70f) reasoning.add("High 2-parameter modified Earth Similarity Index: ESI = ${String.format(Locale.US, "%.2f", it)}")
        }

        // Time languishing in queue
        dto.toiCreated?.let { created ->
            val daysOld = daysSince(created)
            if (daysOld != null) {
                val ageScore = (daysOld / 1460.0).coerceIn(0.0, 1.0).toFloat()
                score += ageScore * 0.1f; weightSum += 0.1f
                if (daysOld > 730) reasoning.add("Catalog row created over ${daysOld / 365} years ago")
            }
        }

        // SYN-337: Penalize incomplete rows using completeness factor so a single populated field cannot inflate score to 1.0
        val maxWeight = 0.85f // depth(0.3) + mag(0.2) + radius(0.25) + age(0.1); HZ is a bonus
        val completeness = (weightSum / maxWeight).coerceIn(0f, 1f)
        val finalScore = if (weightSum > 0f) ((score / weightSum) * (0.5f + 0.5f * completeness)).coerceIn(0f, 1f) else 0f
        val isUnvetted = disposition == TfopwgDisposition.PC || disposition == TfopwgDisposition.APC

        ultraShortPeriodNote(dto.plOrbPer)?.let(reasoning::add)

        return archived.copy(
            worthInvestigatingScore = finalScore,
            earthSimilarityIndex = esi,
            isUnvettedCandidate = isUnvetted,
            scoreReasoning = reasoning
        )
    }

    private fun toKeplerCandidate(dto: KeplerKoiDto): ExoplanetCandidate? {
        val kepoiName = dto.kepoiName?.trim()?.takeIf { it.matches(Regex("""K[0-9]+\.[0-9]+""")) } ?: return null
        val kic = dto.kepId?.takeIf { it > 0 }?.let { "KIC $it" }
        val reasoning = mutableListOf<String>()
        var score = 0f
        var weightSum = 0f

        // SYN-338: Exact status token matching so "UNCONFIRMED" or "NOT CONFIRMED" never matches CONFIRMED
        // Use the Archive's disposition only. The separate Kepler-only disposition
        // does not supply a missing archive disposition (and cannot confirm a planet).
        val rawDisp = dto.koiDisposition?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        val disposition = when (rawDisp) {
            null -> TfopwgDisposition.UNKNOWN
            "CONFIRMED" -> TfopwgDisposition.CONFIRMED
            "FALSE POSITIVE", "FALSE ALARM", "FP", "FA" -> return null
            "CANDIDATE" -> TfopwgDisposition.CANDIDATE
            else -> TfopwgDisposition.UNKNOWN
        }

        dto.koiScore?.takeIf { it in 0.0..1.0 }?.let { scoreVal: Double ->
            score += scoreVal.toFloat().coerceIn(0f, 1f) * 0.35f; weightSum += 0.35f
            if (scoreVal >= 0.85) reasoning.add("Kepler Robovetter disposition score (${String.format(Locale.US, "%.2f", scoreVal)}), not a planet probability")
        }

        dto.koiPrad?.takeIf { it.isFinite() && it > 0.0 }?.let { radius ->
            val plausibility = when {
                radius in 0.5..4.0 -> 1.0f
                radius in 4.0..15.0 -> 0.7f
                else -> 0.3f
            }
            score += plausibility * 0.25f; weightSum += 0.25f
            if (radius in 0.8..1.8) reasoning.add("Small fitted radius (composition undetermined): ${String.format(Locale.US, "%.2f", radius)} R⊕")
        }

        dto.koiKepMag?.takeIf { it.isFinite() }?.let { magVal: Double ->
            val brightnessScore = ((16.0 - magVal) / 6.0).coerceIn(0.0, 1.0).toFloat()
            score += brightnessScore * 0.15f; weightSum += 0.15f
        }

        val hz = AstrophysicsConstants.habitableZoneFluxStatus(dto.koiInsol, dto.koiSteff)
        val inHz = hz == "IN_HZ"
        val esi = calculateEarthSimilarityIndex(dto.koiPrad, dto.koiTeq)

        if (inHz) {
            score += 0.2f; weightSum += 0.2f
            reasoning.add("Within the optimistic insolation screening bounds; habitability is untested")
        }
        esi?.let {
            if (it >= 0.75f) reasoning.add("High 2-parameter modified Earth Similarity Index: ESI = ${String.format(Locale.US, "%.2f", it)}")
        }

        val isUnconfirmed = dto.keplerName.isNullOrBlank() && disposition == TfopwgDisposition.CANDIDATE
        if (isUnconfirmed) {
            reasoning.add("Catalogued Kepler candidate without a confirmed name")
        }

        val completeness = (weightSum / 0.75f).coerceIn(0f, 1f)
        val finalScore = if (weightSum > 0f) ((score / weightSum) * (0.5f + 0.5f * completeness)).coerceIn(0f, 1f) else 0f

        ultraShortPeriodNote(dto.koiPeriod)?.let(reasoning::add)

        return ExoplanetCandidate(
            toiId = kepoiName,
            ticId = "",
            starName = kic.orEmpty(),
            kicId = kic,
            disposition = disposition,
            catalogSource = ExoplanetCatalogSource.KEPLER_KOI,
            officialKoiId = kepoiName,
            archiveObjectKey = "KOI:$kepoiName",
            archiveTable = "Kepler cumulative",
            orbitalPeriodDays = dto.koiPeriod.archivePositive(),
            transitDurationHours = dto.koiDuration.archivePositive(),
            transitDepthPpm = validPpm(dto.koiDepth),
            planetRadiusEarth = dto.koiPrad.archivePositive(),
            planetMassEarth = null,
            insolationEarthFlux = dto.koiInsol.archivePositive(),
            equilibriumTempK = dto.koiTeq.archivePositive(),
            stellarTessMagnitude = null,
            stellarDistancePc = null,
            stellarEffTempK = dto.koiSteff.archivePositive(),
            stellarRadiusSun = dto.koiSrad.archivePositive(),
            createdDate = null,
            lastUpdated = null,
            worthInvestigatingScore = finalScore,
            earthSimilarityIndex = esi,
            isInHabitableZone = inHz,
            isUnvettedCandidate = isUnconfirmed,
            anomalyType = null,
            discoveryMethod = "Transit (Kepler)",
            scoreReasoning = reasoning,
            photometricBand = "Kp",
            tmag = null,
            hostStarTmag = null,
            hzStatus = hz,
            isLocalSnapshot = false,
            radiusProvenance = if (dto.koiPrad.archivePositive() != null) "CATALOG_TRANSIT_RADIUS" else "UNKNOWN"
        )
    }

    private fun toK2Candidate(dto: K2CandidateDto): ExoplanetCandidate? {
        // An EPIC host identifier can refer to multiple candidate signals.
        val name = dto.epicCandName?.trim()?.takeIf { it.matches(Regex("""EPIC [0-9]+\.[0-9]{2}""")) } ?: return null
        val host = name.substringBefore('.')
        val suppliedHost = dto.epicName?.trim()?.takeIf { it.matches(Regex("""EPIC [0-9]+""")) }
        if (suppliedHost != null && suppliedHost != host) return null
        // This DTO is the legacy k2candidates format: % and days, not the unrelated PSCompPars format.
        val depthPpm = dto.plTranDep?.takeIf { it > 0.0 && it <= 100.0 }?.times(10_000.0)
        val durationHours = dto.plTranDur.archivePositive()?.times(24.0)?.takeIf { it.isFinite() }
        val reasoning = mutableListOf<String>()
        val hz = AstrophysicsConstants.habitableZoneFluxStatus(dto.plInsol, dto.stTeff)
        val inHz = hz == "IN_HZ"
        val esi = calculateEarthSimilarityIndex(dto.plRadE, dto.plEqt)

        // SYN-338: Exact status token matching
        val rawK2Disp = dto.k2cDisp?.trim()?.uppercase(Locale.US)?.takeIf { it.isNotBlank() }
        val disposition = when (rawK2Disp) {
            null -> TfopwgDisposition.UNKNOWN
            "FALSE POSITIVE", "FALSE ALARM", "FP", "FA", "REFUTED" -> return null
            "CONFIRMED" -> TfopwgDisposition.CONFIRMED
            "CANDIDATE" -> TfopwgDisposition.CANDIDATE
            else -> TfopwgDisposition.UNKNOWN
        }

        var score = 0f
        var weightSum = 0f
        depthPpm?.let { depth ->
            score += (depth / 5000.0).coerceIn(0.0, 1.0).toFloat() * 0.35f
            weightSum += 0.35f
        }
        dto.stOptMag?.takeIf { it.isFinite() }?.let { mag ->
            score += ((15.0 - mag) / 8.0).coerceIn(0.0, 1.0).toFloat() * 0.2f
            weightSum += 0.2f
        }
        dto.plRadE?.takeIf { it.isFinite() && it > 0.0 }?.let {
            val plausibility = when {
                it in 0.5..4.0 -> 1.0f
                it in 4.0..15.0 -> 0.7f
                else -> 0.25f
            }
            score += plausibility * 0.25f
            weightSum += 0.25f
            if (it in 0.5..4.0) reasoning.add("Radius (${String.format(Locale.US, "%.2f", it)} R⊕) is a size estimate; composition undetermined")
        }
        if (inHz) {
            score += 0.2f
            weightSum += 0.2f
            reasoning.add("Within the optimistic insolation screening bounds; habitability is untested")
        }
        val completeness = (weightSum / 0.80f).coerceIn(0f, 1f)
        val finalScore = if (weightSum > 0f) ((score / weightSum) * (0.5f + 0.5f * completeness)).coerceIn(0f, 1f) else 0f
        esi?.let { if (it > 0.7f) reasoning.add("2-parameter modified Earth Similarity Index: ESI = ${String.format(Locale.US, "%.2f", it)}") }

        ultraShortPeriodNote(dto.plOrbPer)?.let(reasoning::add)

        return ExoplanetCandidate(
            toiId = name,
            ticId = "",
            starName = host,
            disposition = disposition,
            catalogSource = ExoplanetCatalogSource.K2,
            archiveObjectKey = "K2:$name",
            archiveTable = "K2 Candidates",
            parameterReferences = buildMap {
                if (depthPpm != null) put("pl_trandep", "NASA Exoplanet Archive K2 Candidates.pl_trandep (% converted to ppm)")
                if (durationHours != null) put("pl_trandur", "NASA Exoplanet Archive K2 Candidates.pl_trandur (days converted to hours)")
            },
            orbitalPeriodDays = dto.plOrbPer.archivePositive(),
            transitDurationHours = durationHours,
            transitDepthPpm = depthPpm,
            planetRadiusEarth = dto.plRadE.archivePositive(),
            planetMassEarth = null,
            insolationEarthFlux = dto.plInsol.archivePositive(),
            equilibriumTempK = dto.plEqt.archivePositive(),
            stellarTessMagnitude = null,
            stellarDistancePc = null,
            stellarEffTempK = dto.stTeff.archivePositive(),
            stellarRadiusSun = dto.stRad.archivePositive(),
            createdDate = null,
            lastUpdated = null,
            worthInvestigatingScore = finalScore,
            earthSimilarityIndex = esi,
            isInHabitableZone = inHz,
            isUnvettedCandidate = disposition == TfopwgDisposition.CANDIDATE,
            anomalyType = null,
            discoveryMethod = "Transit (K2 Mission)",
            scoreReasoning = reasoning,
            photometricBand = "Optical",
            tmag = null,
            hostStarTmag = null,
            hzStatus = hz,
            isLocalSnapshot = false,
            radiusProvenance = if (dto.plRadE.archivePositive() != null) "CATALOG_TRANSIT_RADIUS" else "UNKNOWN"
        )
    }

    private fun toConfirmedPlanet(dto: ConfirmedExoplanetDto): ExoplanetCandidate? {
        // Use the canonical PSCompPars mapping: TIC is a host identifier, never a planet key.
        val archived = mapNasaConfirmed(dto, System.currentTimeMillis()) ?: return null
        val reasoning = buildList {
            add("Confirmed planet listed by NASA Exoplanet Archive")
            dto.discoveryMethod?.let { add("Discovery method: $it") }
            dto.discFacility?.let { add("Discovery facility: $it") }
            if (archived.hzStatus == "IN_HZ") add("Within the optimistic insolation screening bounds; habitability is untested")
            ultraShortPeriodNote(archived.orbitalPeriodDays)?.let(::add)
        }
        return archived.copy(catalogSource = ExoplanetCatalogSource.CONFIRMED_BENCHMARK,
            scoreReasoning = reasoning)
    }

    private fun validPpm(value: Double?): Double? = value?.takeIf { it > 0 && it <= 1_000_000 }

    // Sanchis-Ojeda et al. (2014), ApJ 787, 47. A period range is not a morphology verdict.
    private fun ultraShortPeriodNote(periodDays: Double?): String? =
        periodDays?.takeIf { it.isFinite() && it > 0.0 && it < 1.0 }
            ?.let { "Ultra-short orbital period (<1 day); composition undetermined" }

    /**
     * 2-Parameter Modified Earth Similarity Index (ESI) using radius & equilibrium temperature
     * (SYN-052: adapted from Schulze-Makuch et al. 2011; Earth reference T_eq = 255 K rather than
     * greenhouse surface T_s = 288 K so radiative equilibrium temperatures are compared on an
     * apples-to-apples scale).
     *
     * IMPORTANT SCIENTIFIC RULE: ESI is defined ONLY when BOTH finite positive radius and
     * temperature are known.
     */
    fun calculateEarthSimilarityIndex(radiusEarth: Double?, tempK: Double?): Float? {
        return com.synthesis.engine.physics.AstrophysicsConstants.radiusEquilibriumSimilarity(radiusEarth, tempK)
    }

    /**
     * Continuous empirical mass-radius relation for exoplanets (Chen & Kipping 2017, ApJ 834, 17).
     * Delegates to [com.synthesis.engine.physics.AstrophysicsConstants.estimateMassEarthChenKipping2017]
     * for a C0-continuous forecast across Terran, Neptunian, and Jovian regimes.
     */
    fun estimateMassFromRadius(radiusEarth: Double?): Double? {
        if (radiusEarth == null || !radiusEarth.isFinite() || radiusEarth <= 0.0) return null
        return com.synthesis.engine.physics.AstrophysicsConstants.estimateMassEarthChenKipping2017(radiusEarth).takeIf { it.isFinite() && it > 0.0 }
    }

    /**
     * Legacy entry point: only the descriptive USP period classification can be
     * derived safely from these inputs. Never infer composition, binary status,
     * population outlier status, or a mass-dependent class from a radius prior.
     */
    @Suppress("UNUSED_PARAMETER")
    fun detectAstrophysicalAnomaly(
        periodDays: Double?,
        radiusEarth: Double?,
        massEarth: Double?,
        tempK: Double?,
        inHz: Boolean
    ): String? = ultraShortPeriodNote(periodDays)

    /** Tests the optimistic Kopparapu flux screen, not equilibrium temperature or habitability. */
    @Suppress("UNUSED_PARAMETER")
    fun isHabitableZone(
        tempK: Double?,
        insolationEarthFlux: Double?,
        starTeffK: Double? = null
    ): Boolean = AstrophysicsConstants.habitableZoneFluxStatus(insolationEarthFlux, starTeffK) == "IN_HZ"

    private fun daysSince(isoDate: String): Long? = try {
        val date = LocalDate.parse(isoDate.take(10))
        ChronoUnit.DAYS.between(date, LocalDate.now())
    } catch (e: Exception) { null }

    /**
     * Planetary Habitability Laboratory (PHL) at UPR Arecibo — Habitable Worlds Catalog.
     * The global gold-standard benchmark for confirmed exoplanets with the highest Earth Similarity Index (ESI).
     */
    fun getPhlHabitableCatalog(): List<ExoplanetCandidate> {
        return listOf(
            ExoplanetCandidate(
                toiId = "Teegarden's Star b",
                ticId = "Teegarden's Star (SO J025300.5+165253)",
                disposition = TfopwgDisposition.CONFIRMED,
                catalogSource = ExoplanetCatalogSource.PHL_HABITABLE,
                orbitalPeriodDays = 4.91,
                transitDurationHours = null,
                transitDepthPpm = null,
                planetRadiusEarth = 1.02,
                planetMassEarth = 1.05,
                insolationEarthFlux = 1.15,
                equilibriumTempK = 264.0,
                stellarTessMagnitude = 11.2,
                stellarDistancePc = 3.83,
                stellarEffTempK = 2904.0,
                stellarRadiusSun = 0.107,
                createdDate = "2019-06-18",
                lastUpdated = "2024-01-15",
                worthInvestigatingScore = 0f,
                earthSimilarityIndex = null,
                isInHabitableZone = true,
                anomalyType = "Habitable Zone Terrestrial Candidate",
                discoveryMethod = "Radial Velocity (CARMENES)",
                discoveryYear = 2019,
                scoreReasoning = listOf(
                    "Highest ESI in the entire PHL Catalog (ESI = 0.95)",
                    "Earth-mass world (1.05 M⊕) at 3.83 parsecs distance",
                    "Temperate equilibrium temperature (264 K, close to Earth's 255 K)",
                    "RV non-transiting planet: radius 1.02 R⊕ is a Chen & Kipping (2017) M-R estimate from Msini"
                )
            ),
            ExoplanetCandidate(
                toiId = "TOI-700 d",
                ticId = "TIC 150428135",
                disposition = TfopwgDisposition.CONFIRMED,
                catalogSource = ExoplanetCatalogSource.PHL_HABITABLE,
                orbitalPeriodDays = 37.42,
                transitDurationHours = 3.21,
                transitDepthPpm = 624.0,
                planetRadiusEarth = 1.14,
                planetMassEarth = null,
                insolationEarthFlux = 0.86,
                equilibriumTempK = 269.0,
                stellarTessMagnitude = 10.91,
                stellarDistancePc = 31.1,
                stellarEffTempK = 3480.0,
                stellarRadiusSun = 0.415,
                createdDate = "2020-01-06",
                lastUpdated = "2023-11-20",
                worthInvestigatingScore = 0f,
                earthSimilarityIndex = null,
                isInHabitableZone = true,
                anomalyType = "Habitable Zone Terrestrial Candidate",
                discoveryMethod = "Transit (NASA TESS & Spitzer)",
                discoveryYear = 2020,
                scoreReasoning = listOf(
                    "First Earth-sized habitable zone planet discovered by NASA TESS",
                    "ESI = 0.93 — 86% of Earth's solar insolation",
                    "Quiet M-dwarf host star with virtually zero flaring activity"
                )
            ),
            ExoplanetCandidate(
                toiId = "Kepler-1649 c",
                ticId = "KIC 6444896",
                disposition = TfopwgDisposition.CONFIRMED,
                catalogSource = ExoplanetCatalogSource.PHL_HABITABLE,
                orbitalPeriodDays = 19.54,
                transitDurationHours = 2.1,
                transitDepthPpm = 1732.0,
                planetRadiusEarth = 1.06,
                planetMassEarth = null,
                insolationEarthFlux = 0.75,
                equilibriumTempK = 234.0,
                stellarTessMagnitude = 16.2,
                stellarDistancePc = 92.4,
                stellarEffTempK = 3240.0,
                stellarRadiusSun = 0.23,
                createdDate = "2020-04-15",
                lastUpdated = "2022-09-10",
                worthInvestigatingScore = 0f,
                earthSimilarityIndex = null,
                isInHabitableZone = true,
                anomalyType = "Habitable Zone Terrestrial Candidate",
                discoveryMethod = "Transit (Kepler False Positive Working Group Recovery)",
                discoveryYear = 2020,
                scoreReasoning = listOf(
                    "Most Earth-like planet in both size (1.06 R⊕) and temperature in Kepler data",
                    "ESI = 0.92, recovered from false-positive algorithmic rejects by human vetting"
                )
            ),
            ExoplanetCandidate(
                toiId = "Proxima Centauri b",
                ticId = "Alpha Centauri C",
                disposition = TfopwgDisposition.CONFIRMED,
                catalogSource = ExoplanetCatalogSource.PHL_HABITABLE,
                orbitalPeriodDays = 11.19,
                transitDurationHours = null,
                transitDepthPpm = null,
                planetRadiusEarth = 1.03,
                planetMassEarth = 1.07,
                insolationEarthFlux = 0.65,
                equilibriumTempK = 234.0,
                stellarTessMagnitude = 7.4,
                stellarDistancePc = 1.30,
                stellarEffTempK = 3042.0,
                stellarRadiusSun = 0.141,
                createdDate = "2016-08-24",
                lastUpdated = "2024-03-01",
                worthInvestigatingScore = 0f,
                earthSimilarityIndex = null,
                isInHabitableZone = true,
                anomalyType = "Habitable Zone Terrestrial Candidate",
                discoveryMethod = "Radial Velocity (ESO HARPS & UVES)",
                discoveryYear = 2016,
                scoreReasoning = listOf(
                    "Closest known exoplanet to our Solar System (1.30 pc / 4.24 light-years)",
                    "ESI = 0.87, primary target for interstellar flyby probe missions (Breakthrough Starshot)",
                    "RV non-transiting planet: radius 1.03 R⊕ is a Chen & Kipping (2017) M-R estimate from Msini"
                )
            ),
            ExoplanetCandidate(
                toiId = "TRAPPIST-1 e",
                ticId = "2MASS J23062928-0502285",
                disposition = TfopwgDisposition.CONFIRMED,
                catalogSource = ExoplanetCatalogSource.PHL_HABITABLE,
                orbitalPeriodDays = 6.10,
                transitDurationHours = 0.9,
                transitDepthPpm = 4990.0,
                planetRadiusEarth = 0.92,
                planetMassEarth = 0.69,
                insolationEarthFlux = 0.66,
                equilibriumTempK = 251.0,
                stellarTessMagnitude = 14.5,
                stellarDistancePc = 12.1,
                stellarEffTempK = 2566.0,
                stellarRadiusSun = 0.119,
                createdDate = "2017-02-22",
                lastUpdated = "2026-09-01",
                worthInvestigatingScore = 0f,
                earthSimilarityIndex = null,
                isInHabitableZone = true,
                anomalyType = "Habitable Zone Terrestrial Candidate",
                discoveryMethod = "Transit (TRAPPIST & Spitzer & Kepler)",
                discoveryYear = 2017,
                scoreReasoning = listOf(
                    "Rocky core composition closely matching Earth's iron/silicate ratio (Agol et al. 2021)",
                    "JWST NIRSpec PRISM DREAMS (2025–2026) ruled out a puffy H2-dominated primary atmosphere (>3σ); bare rock vs thin secondary atmosphere remains open"
                )
            ),
            ExoplanetCandidate(
                toiId = "LHS 1140 b",
                ticId = "TIC 92226327",
                disposition = TfopwgDisposition.CONFIRMED,
                catalogSource = ExoplanetCatalogSource.PHL_HABITABLE,
                orbitalPeriodDays = 24.74,
                transitDurationHours = 2.1,
                transitDepthPpm = 5100.0,
                planetRadiusEarth = 1.73,
                planetMassEarth = 5.60,
                insolationEarthFlux = 0.43,
                equilibriumTempK = 226.0,
                stellarTessMagnitude = 10.9,
                stellarDistancePc = 15.0,
                stellarEffTempK = 3216.0,
                stellarRadiusSun = 0.216,
                createdDate = "2017-04-19",
                lastUpdated = "2024-07-12",
                worthInvestigatingScore = 0f,
                earthSimilarityIndex = null,
                isInHabitableZone = true,
                anomalyType = "Habitable Zone Terrestrial Candidate",
                discoveryMethod = "Transit & Radial Velocity (MEarth & HARPS)",
                discoveryYear = 2017,
                scoreReasoning = listOf(
                    "Candidate Ocean World; JWST ruled out a thick H2 envelope and found a tentative (~2.3σ) N2-rich atmosphere hint (Cadieux et al. 2024)",
                    "Dense, low-activity M-dwarf host star, highly favorable for atmospheric retention"
                )
            ),
            ExoplanetCandidate(
                toiId = "Kepler-452 b",
                ticId = "KIC 8311864",
                disposition = TfopwgDisposition.CONFIRMED,
                catalogSource = ExoplanetCatalogSource.PHL_HABITABLE,
                orbitalPeriodDays = 384.84,
                transitDurationHours = 10.5,
                transitDepthPpm = 200.0,
                planetRadiusEarth = 1.63,
                planetMassEarth = null,
                insolationEarthFlux = 1.10,
                equilibriumTempK = 265.0,
                stellarTessMagnitude = 13.4,
                stellarDistancePc = 560.0,
                stellarEffTempK = 5757.0,
                stellarRadiusSun = 1.11,
                createdDate = "2015-07-23",
                lastUpdated = "2022-01-10",
                worthInvestigatingScore = 0f,
                earthSimilarityIndex = null,
                isInHabitableZone = true,
                anomalyType = "Long-Period Transit Candidate",
                discoveryMethod = "Transit (NASA Kepler)",
                discoveryYear = 2015,
                scoreReasoning = listOf(
                    "Orbit around a G2V Solar Twin star with a 384-day year (closest analogue to Earth's year)",
                    "ESI = 0.83, super-Earth in the circumstellar habitable zone of a Sun-like star"
                )
            ),
            ExoplanetCandidate(
                toiId = "K2-18 b",
                ticId = "EPIC 201912552",
                disposition = TfopwgDisposition.CONFIRMED,
                catalogSource = ExoplanetCatalogSource.PHL_HABITABLE,
                orbitalPeriodDays = 32.94,
                transitDurationHours = 2.7,
                transitDepthPpm = 2800.0,
                planetRadiusEarth = 2.61,
                planetMassEarth = 8.63,
                insolationEarthFlux = 0.94,
                equilibriumTempK = 255.0,
                stellarTessMagnitude = 11.2,
                stellarDistancePc = 38.0,
                stellarEffTempK = 3457.0,
                stellarRadiusSun = 0.41,
                createdDate = "2015-06-01",
                lastUpdated = "2024-04-10",
                worthInvestigatingScore = 0f,
                earthSimilarityIndex = null,
                isInHabitableZone = true,
                anomalyType = "Temperate Sub-Neptune (HZ Candidate)",
                discoveryMethod = "Transit (NASA K2 Mission)",
                discoveryYear = 2015,
                scoreReasoning = listOf(
                    "JWST NIRISS/NIRSpec confirmed CH4 and CO2 in a H2-rich atmosphere (Madhusudhan et al. 2023); tentative DMS claims remain unconfirmed and disputed as of 2026",
                    "Candidate Hycean or supercritical sub-Neptune in the circumstellar habitable zone"
                )
            ),
            ExoplanetCandidate(
                toiId = "Wolf 1069 b",
                ticId = "TIC 352617553",
                disposition = TfopwgDisposition.CONFIRMED,
                catalogSource = ExoplanetCatalogSource.PHL_HABITABLE,
                orbitalPeriodDays = 15.56,
                transitDurationHours = null,
                transitDepthPpm = null,
                planetRadiusEarth = 1.08,
                planetMassEarth = 1.26,
                insolationEarthFlux = 0.65,
                equilibriumTempK = 250.0,
                stellarTessMagnitude = 9.8,
                stellarDistancePc = 9.6,
                stellarEffTempK = 3158.0,
                stellarRadiusSun = 0.18,
                createdDate = "2023-01-05",
                lastUpdated = "2024-02-01",
                worthInvestigatingScore = 0f,
                earthSimilarityIndex = null,
                isInHabitableZone = true,
                anomalyType = "Habitable Zone Terrestrial Candidate",
                discoveryMethod = "Radial Velocity (CARMENES)",
                discoveryYear = 2023,
                scoreReasoning = listOf(
                    "Earth-mass planet (1.26 M⊕) within 10 parsecs of Earth",
                    "ESI = 0.85, retains magnetic dynamo potential according to geophysical models",
                    "RV non-transiting planet: radius 1.08 R⊕ is a Chen & Kipping (2017) M-R estimate from Msini"
                )
            )
        ).map { item ->
            val isRvOnly = item.transitDepthPpm == null && item.discoveryMethod?.contains("Radial Velocity", ignoreCase = true) == true
            val recomputedEsi = calculateEarthSimilarityIndex(item.planetRadiusEarth, item.equilibriumTempK)
            val recomputedHz = isHabitableZone(item.equilibriumTempK, item.insolationEarthFlux, item.stellarEffTempK)
            item.copy(
                earthSimilarityIndex = recomputedEsi,
                isInHabitableZone = recomputedHz,
                lastUpdated = "2026-12-16 (Static Snapshot)",
                isLocalSnapshot = true,
                photometricBand = "Catalog_Mag",
                tmag = null,
                hostStarTmag = null,
                planetMassEarth = null,
                hzStatus = AstrophysicsConstants.habitableZoneFluxStatus(item.insolationEarthFlux, item.stellarEffTempK),
                esi = recomputedEsi,
                scoreReasoning = item.scoreReasoning.filterNot { it.contains("ESI", ignoreCase = true) },
                radiusProvenance = if (isRvOnly) "ESTIMATED_MR_RELATION" else "LITERATURE_TRANSIT_MEASURED"
            )
        }
    }

    /**
     * ESA CHEOPS & Gaia Catalog: European Space Agency space missions specializing
     * in ultra-high precision transit photometry (CHEOPS) and micro-arcsecond astrometry (Gaia DR3).
     */
    fun getCheopsAndGaiaCatalog(): List<ExoplanetCandidate> {
        return listOf(
            ExoplanetCandidate(
                toiId = "Nu2 Lupi d",
                ticId = "HD 136352 d",
                disposition = TfopwgDisposition.CONFIRMED,
                catalogSource = ExoplanetCatalogSource.CHEOPS_GAIA,
                orbitalPeriodDays = 107.1361, // Ehrenreich et al. 2023 / Delrez et al. 2021 (Nature Astronomy 5, 775)
                transitDurationHours = 9.1,
                transitDepthPpm = 860.0,
                planetRadiusEarth = 2.56,
                planetMassEarth = 8.82,
                insolationEarthFlux = 5.70,
                equilibriumTempK = 394.0, // Delrez et al. 2021 (A_B = 0.3)
                stellarTessMagnitude = 5.2,
                stellarDistancePc = 14.6,
                stellarEffTempK = 5664.0,
                stellarRadiusSun = 1.05,
                createdDate = "2019-04-01",
                lastUpdated = "2026-12-16 (Static Snapshot)",
                worthInvestigatingScore = 0f,
                earthSimilarityIndex = null,
                isInHabitableZone = false,
                anomalyType = "Long-Period Transit Candidate",
                discoveryMethod = "Radial Velocity (HARPS 2019) & Transit (ESA CHEOPS 2021)",
                discoveryYear = 2019,
                scoreReasoning = listOf(
                    "Serendipitous transit observed by ESA CHEOPS (Delrez et al. 2021; refined P=107.1361 d by Ehrenreich et al. 2023) around naked-eye star HD 136352",
                    "Precise density measured by ESA CHEOPS: water/volatile-rich sub-Neptune (up to ~25% water by mass)"
                )
            ),
            ExoplanetCandidate(
                toiId = "LTT 9779 b",
                ticId = "TIC 183985250",
                disposition = TfopwgDisposition.CONFIRMED,
                catalogSource = ExoplanetCatalogSource.CHEOPS_GAIA,
                orbitalPeriodDays = 0.79,
                transitDurationHours = 1.4,
                transitDepthPpm = 2200.0,
                planetRadiusEarth = 4.72,
                planetMassEarth = 29.3,
                insolationEarthFlux = 1250.0,
                equilibriumTempK = 2000.0,
                stellarTessMagnitude = 9.7,
                stellarDistancePc = 80.6,
                stellarEffTempK = 5443.0,
                stellarRadiusSun = 0.95,
                createdDate = "2020-09-21",
                lastUpdated = "2026-12-01",
                worthInvestigatingScore = 0f,
                earthSimilarityIndex = null,
                isInHabitableZone = false,
                anomalyType = "Neptunian Desert Anomaly",
                discoveryMethod = "Transit (NASA TESS 2020; Albedo by ESA CHEOPS 2023)",
                discoveryYear = 2020,
                scoreReasoning = listOf(
                    "The 'Mirror Planet' — highest geometric albedo measured for an exoplanet (~0.80, Hoyer et al. 2023 via ESA CHEOPS)",
                    "Ultra-hot Neptune surviving deep in the Neptunian Desert thanks to reflective metallic/silicate clouds"
                )
            ),
            ExoplanetCandidate(
                toiId = "WASP-103 b",
                ticId = "2MASS J16371556+0711000",
                disposition = TfopwgDisposition.CONFIRMED,
                catalogSource = ExoplanetCatalogSource.CHEOPS_GAIA,
                orbitalPeriodDays = 0.92,
                transitDurationHours = 1.8,
                transitDepthPpm = 17500.0,
                planetRadiusEarth = 17.1,
                planetMassEarth = 474.0,
                insolationEarthFlux = 3400.0,
                equilibriumTempK = 2510.0,
                stellarTessMagnitude = 11.8,
                stellarDistancePc = 470.0,
                stellarEffTempK = 6110.0,
                stellarRadiusSun = 1.44,
                createdDate = "2014-01-13",
                lastUpdated = "2026-12-01",
                worthInvestigatingScore = 0f,
                earthSimilarityIndex = null,
                isInHabitableZone = false,
                anomalyType = "Ultra-Short Period Hot Jupiter (USP)",
                discoveryMethod = "Transit (SuperWASP 2014; Tidal Love Number k2 by ESA CHEOPS 2022)",
                discoveryYear = 2014,
                scoreReasoning = listOf(
                    "First direct detection of the non-spherical, rugby-ball tidal deformation of an exoplanet (Barros et al. 2022)",
                    "CHEOPS measured the Love number k2, revealing internal composition similar to Jupiter"
                )
            ),
            ExoplanetCandidate(
                toiId = "WASP-189 b",
                ticId = "HD 133112 b",
                disposition = TfopwgDisposition.CONFIRMED,
                catalogSource = ExoplanetCatalogSource.CHEOPS_GAIA,
                orbitalPeriodDays = 2.72,
                transitDurationHours = 4.3,
                transitDepthPpm = 3900.0,
                planetRadiusEarth = 17.9,
                planetMassEarth = 635.0,
                insolationEarthFlux = 4800.0,
                equilibriumTempK = 3200.0,
                stellarTessMagnitude = 6.6,
                stellarDistancePc = 99.0,
                stellarEffTempK = 8000.0,
                stellarRadiusSun = 2.36,
                createdDate = "2018-09-12",
                lastUpdated = "2026-12-01",
                worthInvestigatingScore = 0f,
                earthSimilarityIndex = null,
                isInHabitableZone = false,
                anomalyType = "Hot Jupiter",
                discoveryMethod = "Transit (WASP-South 2018; First ESA CHEOPS Science Study 2020)",
                discoveryYear = 2018,
                scoreReasoning = listOf(
                    "One of the hottest known exoplanets (3200 K), orbiting an A-type star that rotates rapidly",
                    "CHEOPS occultation measurements (Lendl et al. 2020) revealed gravity darkening on the host star"
                )
            ),
            ExoplanetCandidate(
                toiId = "Gaia-1 b",
                ticId = "Gaia DR3 3026325426682637824",
                disposition = TfopwgDisposition.CONFIRMED,
                catalogSource = ExoplanetCatalogSource.CHEOPS_GAIA,
                orbitalPeriodDays = 3.052524, // Panahi et al. 2022, A&A 663, A101
                transitDurationHours = 2.86,
                transitDepthPpm = 11200.0,
                planetRadiusEarth = 13.78, // 1.229 R_J (Panahi et al. 2022, A&A 663, A101)
                planetMassEarth = 534.0,   // 1.68 M_J
                insolationEarthFlux = 346.0,
                equilibriumTempK = 1201.0, // Panahi et al. 2022 (1201 ± 7 K)
                stellarTessMagnitude = 12.1,
                stellarDistancePc = 367.0,
                stellarEffTempK = 5470.0,
                stellarRadiusSun = 0.95,
                createdDate = "2022-06-13",
                lastUpdated = "2026-12-16 (Static Snapshot)",
                worthInvestigatingScore = 0f,
                earthSimilarityIndex = null,
                isInHabitableZone = false,
                anomalyType = "Hot Jupiter",
                discoveryMethod = "Transit Photometry (ESA Gaia DR3 • Panahi et al. 2022)",
                discoveryYear = 2022,
                scoreReasoning = listOf(
                    "First confirmed transiting exoplanet discovered directly in ESA Gaia DR3 photometry (Panahi et al. 2022, A&A 663, A101)",
                    "Confirmed via radial velocity follow-up (PEPSI/LBT); Hot Jupiter with P = 3.052524 d, M = 1.68 M_J, Teq = 1201 K"
                )
            )
        ).map { item ->
            val recomputedEsi = calculateEarthSimilarityIndex(item.planetRadiusEarth, item.equilibriumTempK)
            val recomputedHz = isHabitableZone(item.equilibriumTempK, item.insolationEarthFlux, item.stellarEffTempK)
            item.copy(
                earthSimilarityIndex = recomputedEsi,
                isInHabitableZone = recomputedHz,
                lastUpdated = "2026-12-16 (Static Snapshot)",
                isLocalSnapshot = true,
                photometricBand = "Catalog_Mag",
                tmag = null,
                hostStarTmag = null,
                planetMassEarth = null,
                hzStatus = AstrophysicsConstants.habitableZoneFluxStatus(item.insolationEarthFlux, item.stellarEffTempK),
                esi = recomputedEsi,
                scoreReasoning = item.scoreReasoning.filterNot { it.contains("ESI", ignoreCase = true) },
                radiusProvenance = "LITERATURE_TRANSIT_MEASURED"
            )
        }
    }
}

