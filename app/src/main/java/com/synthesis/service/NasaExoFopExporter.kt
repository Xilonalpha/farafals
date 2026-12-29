package com.synthesis.service

import android.content.Context
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.synthesis.data.local.dao.PureTicDao
import com.synthesis.data.local.dao.XilonDiscoveryDao
import com.synthesis.data.local.entity.XilonDiscoveryEntity
import com.synthesis.engine.astrometry.AstrometryEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

@Singleton
class NasaExoFopExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val xilonDiscoveryDao: XilonDiscoveryDao,
    private val pureTicDao: PureTicDao,
    private val astrometryEngine: AstrometryEngine,
    val validationEngine: com.synthesis.engine.validation.TessHeasarcValidationEngine
) {

    // SYN-121: Strict RFC 8259 JSON — NEVER serialize NaN/Infinity as unquoted special tokens
    private val gson: Gson = GsonBuilder()
        .setPrettyPrinting()
        .create()

    private fun Double?.finiteOrNull(): Double? = this?.takeIf { it.isFinite() }

    data class ExoFopCtoiRecord(
        val ticId: Long?,
        val ticIdValid: Boolean = ticId != null && ticId > 0L,
        val targetName: String,
        val sector: String,
        val raDeg: Double?,
        val decDeg: Double?,
        val raSexagesimal: String,
        val decSexagesimal: String,
        val galacticLongitudeDeg: Double?,
        val galacticLatitudeDeg: Double?,
        val coordFrame: String = "ICRS_J2000",
        val epochBjdTdb: Double?,
        val epochBtjd: Double?,
        val epochTimeScale: String = "UNAVAILABLE",
        val orbitalPeriodDays: Double?,
        val transitDurationHours: Double?,
        val transitDurationDays: Double?,
        val depthPpm: Double?,
        val depthPercent: Double?,
        val depthFluxFraction: Double?,
        val signalToNoiseRatio: Double?,
        val planetRadiusEarth: Double?,
        val planetRadiusJupiter: Double?,
        val planetMassEarth: Double?,
        val semiMajorAxisAu: Double?,
        val equilibriumTempK: Double?,
        val surfaceGravityG: Double?,
        val bulkDensityGcm3: Double?,
        val isHabitableZone: Boolean,
        val ctoiDisposition: String,
        val submissionReady: Boolean = false,
        val verdictTitle: String,
        val archivalStatus: String,
        val notes: String?,
        val exportTimestampUtc: String,
        val provenance: String = "SYNTHESIS XILON-SPARK Photometry Pipeline",
        val geometricEstimatedSector: String? = null,
        val sectorVerificationStatus: String = "UNVERIFIED_GEOMETRIC_ONLY"
    )

    data class NasaExoFopReport(
        val mission: String = "NASA Transiting Exoplanet Survey Satellite (TESS)",
        val facility: String = "NASA Exoplanet Science Institute (NExScI) / ExoFOP-TESS",
        val standardSpecification: String = "SYNTHESIS internal research export; ExoFOP submission compatibility not verified",
        val submissionReady: Boolean = false,
        val pipelineSoftware: String = "SYNTHESIS Space Science OS (XILON Autonomous Transit Detector & SPARK Engine)",
        val generatedAtUtc: String,
        val totalDiscoveriesExported: Int,
        val discoveries: List<ExoFopCtoiRecord>,
        val exporterBuild: Map<String,String?> = com.synthesis.AppBuildIdentity.current.fields()
    )

    suspend fun exportAllDiscoveriesJson(): String = withContext(Dispatchers.IO) {
        val entities = xilonDiscoveryDao.getDiscoveriesList()
        val records = entities.map { convertEntityToCtoiRecord(it) }
        val nowIso = getUtcTimestampIso()

        val report = NasaExoFopReport(
            generatedAtUtc = nowIso,
            totalDiscoveriesExported = records.size,
            discoveries = records
        )

        gson.toJson(report)
    }

    suspend fun exportAllDiscoveriesCsv(): String = withContext(Dispatchers.IO) {
        val entities = xilonDiscoveryDao.getDiscoveriesList()
        val records = entities.map { convertEntityToCtoiRecord(it) }
        buildCsvFromRecords(records)
    }

    suspend fun exportSingleDiscoveryJson(id: Int): String? = withContext(Dispatchers.IO) {
        val entity = xilonDiscoveryDao.getById(id) ?: return@withContext null
        val record = convertEntityToCtoiRecord(entity)
        val report = NasaExoFopReport(
            generatedAtUtc = getUtcTimestampIso(),
            totalDiscoveriesExported = 1,
            discoveries = listOf(record)
        )
        gson.toJson(report)
    }

    suspend fun exportSingleDiscoveryCsv(id: Int): String? = withContext(Dispatchers.IO) {
        val entity = xilonDiscoveryDao.getById(id) ?: return@withContext null
        val record = convertEntityToCtoiRecord(entity)
        buildCsvFromRecords(listOf(record))
    }

    /**
     * SYN-405: Exports all distinct analyses for a given TIC when multiple candidate periods/analyses
     * exist for the same host star, avoiding arbitrary LIMIT 1 selection without analysis ID.
     */
    suspend fun exportAllDiscoveriesByTicJson(ticId: String): String? = withContext(Dispatchers.IO) {
        val cleanTic = ticId.replace("TIC", "", ignoreCase = true).trim()
        val entities = xilonDiscoveryDao.getAllByTicId(cleanTic)
        if (entities.isEmpty()) return@withContext null
        val records = entities.map { convertEntityToCtoiRecord(it) }
        val report = NasaExoFopReport(
            generatedAtUtc = getUtcTimestampIso(),
            totalDiscoveriesExported = records.size,
            discoveries = records
        )
        gson.toJson(report)
    }

    suspend fun exportDiscoveryByTicJson(ticId: String, requireUniqueAnalysis: Boolean = true): String? = withContext(Dispatchers.IO) {
        val cleanTic = ticId.replace("TIC", "", ignoreCase = true).trim()
        val entities = xilonDiscoveryDao.getAllByTicId(cleanTic)
        if (entities.isEmpty()) return@withContext null
        if (requireUniqueAnalysis && entities.size > 1) {
            throw IllegalStateException(
                "Ambiguous TIC export: ${entities.size} distinct analyses exist for TIC $cleanTic. " +
                    "Use exportSingleDiscoveryJson(analysisId) or exportAllDiscoveriesByTicJson(ticId)."
            )
        }
        val record = convertEntityToCtoiRecord(entities.first())
        val report = NasaExoFopReport(
            generatedAtUtc = getUtcTimestampIso(),
            totalDiscoveriesExported = 1,
            discoveries = listOf(record)
        )
        gson.toJson(report)
    }

    suspend fun exportDiscoveryByTicCsv(ticId: String, requireUniqueAnalysis: Boolean = true): String? = withContext(Dispatchers.IO) {
        val cleanTic = ticId.replace("TIC", "", ignoreCase = true).trim()
        val entities = xilonDiscoveryDao.getAllByTicId(cleanTic)
        if (entities.isEmpty()) return@withContext null
        if (requireUniqueAnalysis && entities.size > 1) {
            throw IllegalStateException(
                "Ambiguous TIC export: ${entities.size} distinct analyses exist for TIC $cleanTic. " +
                    "Use exportSingleDiscoveryCsv(analysisId)."
            )
        }
        val record = convertEntityToCtoiRecord(entities.first())
        buildCsvFromRecords(listOf(record))
    }

    suspend fun exportDetectionResultJson(
        res: com.synthesis.domain.model.xilon.XilonDetectionResult,
        verifiedEpochBjd: Double? = null,
        epochTimeScale: String? = null
    ): String = withContext(Dispatchers.IO) {
        val entity = XilonDiscoveryEntity(
            ticId = res.star.ticId,
            canonicalName = res.archivalCrossMatch.canonicalName,
            sector = res.sector,
            verdict = res.verdict.name,
            verdictTitle = res.verdictTitle,
            verdictSummary = res.verdictSummary,
            periodDays = res.orbitalPeriodDays,
            depthPpm = res.transitDepthPpm,
            durationHours = res.transitDurationHours,
            planetRadiusEarth = res.derivedPlanetRadiusEarth,
            planetMassEarth = res.derivedPlanetMassEarth,
            surfaceGravityG = res.surfaceGravityEarthG,
            bulkDensityGcm3 = res.planetDensityGcm3,
            equilibriumTempK = res.derivedEquilibriumTempK,
            snr = res.signalToNoiseRatio,
            isHabitableZone = res.isHabitableZone,
            archetype = res.compositionClass?.label,
            archivalStatus = res.archivalCrossMatch.status.name,
            raDeg = res.star.ra ?: res.astrometry?.raDeg,
            decDeg = res.star.dec ?: res.astrometry?.decDeg,
            epochBjd = verifiedEpochBjd
        )
        val record = convertEntityToCtoiRecord(entity, explicitEpochTimeScale = epochTimeScale)
        val report = NasaExoFopReport(
            generatedAtUtc = getUtcTimestampIso(),
            totalDiscoveriesExported = 1,
            discoveries = listOf(record)
        )
        gson.toJson(report)
    }

    suspend fun exportDetectionResultCsv(
        res: com.synthesis.domain.model.xilon.XilonDetectionResult,
        verifiedEpochBjd: Double? = null,
        epochTimeScale: String? = null
    ): String = withContext(Dispatchers.IO) {
        val entity = XilonDiscoveryEntity(
            ticId = res.star.ticId,
            canonicalName = res.archivalCrossMatch.canonicalName,
            sector = res.sector,
            verdict = res.verdict.name,
            verdictTitle = res.verdictTitle,
            verdictSummary = res.verdictSummary,
            periodDays = res.orbitalPeriodDays,
            depthPpm = res.transitDepthPpm,
            durationHours = res.transitDurationHours,
            planetRadiusEarth = res.derivedPlanetRadiusEarth,
            planetMassEarth = res.derivedPlanetMassEarth,
            surfaceGravityG = res.surfaceGravityEarthG,
            bulkDensityGcm3 = res.planetDensityGcm3,
            equilibriumTempK = res.derivedEquilibriumTempK,
            snr = res.signalToNoiseRatio,
            isHabitableZone = res.isHabitableZone,
            archetype = res.compositionClass?.label,
            archivalStatus = res.archivalCrossMatch.status.name,
            raDeg = res.star.ra ?: res.astrometry?.raDeg,
            decDeg = res.star.dec ?: res.astrometry?.decDeg,
            epochBjd = verifiedEpochBjd
        )
        val record = convertEntityToCtoiRecord(entity, explicitEpochTimeScale = epochTimeScale)
        buildCsvFromRecords(listOf(record))
    }

    suspend fun saveReportToFile(content: String, fileName: String): File = withContext(Dispatchers.IO) {
        val exportDir = File(context.filesDir, "exofop_exports").apply {
            if (!exists()) mkdirs()
        }
        val targetFile = File(exportDir, fileName)
        targetFile.writeText(content, Charsets.UTF_8)
        targetFile
    }

    suspend fun convertEntityToCtoiRecord(
        entity: XilonDiscoveryEntity,
        explicitEpochTimeScale: String? = null
    ): ExoFopCtoiRecord = withContext(Dispatchers.IO) {
        // SYN-117: Strictly validate full positive numeric TIC ID; NEVER silently coerce invalid IDs to 0L
        val cleanTicStr = entity.ticId.trim().removePrefix("TIC").removePrefix("tic").trim()
        val cleanTicLong: Long? = if (cleanTicStr.matches(Regex("^\\d+$"))) {
            cleanTicStr.toLongOrNull()?.takeIf { it > 0L }
        } else {
            null
        }
        val resolvedCoords = resolveIcrsCoordinatesOrNull(entity)
        val raDeg = resolvedCoords?.first.finiteOrNull()
        val decDeg = resolvedCoords?.second.finiteOrNull()
        val galactic = if (raDeg != null && decDeg != null) {
            astrometryEngine.equatorialToGalactic(raDeg, decDeg)
        } else {
            null
        }
        val raSexagesimal = if (raDeg != null) astrometryEngine.formatSexagesimalRa(raDeg) else "N/A"
        val decSexagesimal = if (decDeg != null) astrometryEngine.formatSexagesimalDec(decDeg) else "N/A"

        // SYN-118 & SYN-122: Never infer BJD_TDB solely from numeric magnitude (> 2400000); preserve explicit timescale provenance
        val rawEpoch = entity.epochBjd.finiteOrNull()?.takeIf { it > 2_400_000.0 }
        val resolvedTimeScale = when {
            rawEpoch == null -> "UNAVAILABLE"
            !explicitEpochTimeScale.isNullOrBlank() -> explicitEpochTimeScale
            else -> "UNVERIFIED_JD_SCALE_STORED_AS_EPOCH_BJD"
        }
        val isVerifiedBjdTdb = resolvedTimeScale.equals("BJD_TDB", ignoreCase = true)
        val epochBjdOut = rawEpoch.takeIf { isVerifiedBjdTdb }
        val epochBtjdOut = if (rawEpoch != null && isVerifiedBjdTdb) rawEpoch - 2457000.0 else null

        val periodDays = entity.periodDays.finiteOrNull()?.takeIf { it > 0.0 }
        val durationHours = entity.durationHours.finiteOrNull()?.takeIf { it >= 0.0 }
        val depthPpm = entity.depthPpm.finiteOrNull()?.takeIf { it >= 0.0 && it < 1_000_000.0 }
        val depthPercent = depthPpm?.div(10000.0)
        val depthFraction = depthPpm?.div(1_000_000.0)
        val durationDays = durationHours?.div(24.0)
        val snr = entity.snr.finiteOrNull()

        val radiusEarth = entity.planetRadiusEarth.finiteOrNull()?.takeIf { it > 0.0 }
        val radiusJupiter = radiusEarth?.div(com.synthesis.engine.physics.AstrophysicsConstants.R_JUPITER_PER_R_EARTH)
        val pureStarForMass = if (cleanTicLong != null) pureTicDao.getByTicId(cleanTicStr) else null
        val starMassSolar = pureStarForMass?.stellarMassSun?.finiteOrNull()?.takeIf { it > 0.05 }
        val semiMajorAu = if (starMassSolar != null && periodDays != null) {
            com.synthesis.engine.physics.AstrophysicsConstants.semiMajorAxisAu(starMassSolar, periodDays).finiteOrNull()
        } else null

        // SYN-119 & SYN-120: Exact enum/token disposition matching (NEVER contains("CONFIRMED"), which matches UNCONFIRMED!),
        // and NEVER auto-promote to PC purely from SNR >= 7.1 without an explicit candidate/vetted verdict.
        val verdictNorm = entity.verdict.trim().uppercase(Locale.US)
        val archivalNorm = entity.archivalStatus.trim().uppercase(Locale.US)
        val confirmedTokens = setOf("CONFIRMED", "CONFIRMED_EXOPLANET", "CONFIRMED_PLANET", "KNOWN_PLANET", "KP", "CP")
        val ebTokens = setOf("ECLIPSING_BINARY", "EB", "GRAZING_EB", "CONTACT_BINARY")
        val fpTokens = setOf("FALSE_POSITIVE", "FP", "INSTRUMENTAL_ARTIFACT", "NEB", "BEB")
        val pcTokens = setOf("PLANET_CANDIDATE", "TRANSIT_CANDIDATE", "VALIDATED_CANDIDATE", "PC", "HIGH_PRIORITY_CANDIDATE", "CANDIDATE")

        val ctoiDisposition = when {
            cleanTicLong == null -> "INVALID_TIC"
            (verdictNorm in confirmedTokens || archivalNorm in confirmedTokens) &&
                (verdictNorm in ebTokens || archivalNorm in ebTokens || verdictNorm in fpTokens || archivalNorm in fpTokens) -> "AMB"
            verdictNorm in confirmedTokens || archivalNorm in confirmedTokens -> "KP"
            verdictNorm in ebTokens || archivalNorm in ebTokens -> "EB"
            verdictNorm in fpTokens || archivalNorm in fpTokens -> "FP"
            verdictNorm in pcTokens -> "PC"
            else -> "AMB"
        }

        val pointingAudit = if (raDeg != null && decDeg != null) {
            validationEngine.auditTessPointing(
                ticId = entity.ticId,
                raDeg = raDeg,
                decDeg = decDeg,
                claimedSectorStr = entity.sector
            )
        } else null

        val originalSector = entity.sector
        val geometricEstimate = pointingAudit?.suggestedCorrectSector?.takeIf { it.isNotBlank() }
        val verificationStatus = when {
            pointingAudit == null -> "UNVERIFIED_NO_COORDS"
            pointingAudit.isArchiveHeaderVerified -> "ARCHIVE_HEADER_VERIFIED"
            pointingAudit.pointingMismatchFlag -> "GEOMETRIC_FOV_MISMATCH_UNVERIFIED"
            else -> "GEOMETRIC_FOV_CONSISTENT_UNVERIFIED"
        }
        val baseNotes = entity.verdictSummary
        val noteParts = mutableListOf<String>()
        if (baseNotes.isNotBlank()) noteParts.add(baseNotes)
        noteParts.add("INTERNAL REVIEW ONLY: independent vetting and submission schema not certified")
        if (cleanTicLong == null) noteParts.add("[INVALID_TIC_ID: raw='${entity.ticId}']")
        if (pointingAudit?.pointingMismatchFlag == true && geometricEstimate != null) {
            noteParts.add("[GEOMETRIC FOV WARNING (not HEASARC-verified): original sector='$originalSector', geometric FOV estimate='$geometricEstimate']")
        }
        val auditNotes = noteParts.joinToString(" | ").ifBlank { null }

        ExoFopCtoiRecord(
            ticId = cleanTicLong,
            ticIdValid = cleanTicLong != null,
            targetName = entity.canonicalName.ifBlank { if (cleanTicLong != null) "TIC $cleanTicLong" else "UNKNOWN_TIC" },
            sector = originalSector,
            raDeg = raDeg,
            decDeg = decDeg,
            raSexagesimal = raSexagesimal,
            decSexagesimal = decSexagesimal,
            galacticLongitudeDeg = galactic?.lDeg.finiteOrNull(),
            galacticLatitudeDeg = galactic?.bDeg.finiteOrNull(),
            epochBjdTdb = epochBjdOut,
            epochBtjd = epochBtjdOut,
            epochTimeScale = resolvedTimeScale,
            orbitalPeriodDays = periodDays,
            transitDurationHours = durationHours,
            transitDurationDays = durationDays,
            depthPpm = depthPpm,
            depthPercent = depthPercent,
            depthFluxFraction = depthFraction,
            signalToNoiseRatio = snr,
            planetRadiusEarth = radiusEarth,
            planetRadiusJupiter = radiusJupiter,
            planetMassEarth = entity.planetMassEarth.finiteOrNull(),
            semiMajorAxisAu = semiMajorAu,
            equilibriumTempK = entity.equilibriumTempK.finiteOrNull(),
            surfaceGravityG = entity.surfaceGravityG.finiteOrNull(),
            bulkDensityGcm3 = entity.bulkDensityGcm3.finiteOrNull(),
            isHabitableZone = entity.isHabitableZone,
            ctoiDisposition = ctoiDisposition,
            verdictTitle = entity.verdictTitle,
            archivalStatus = entity.archivalStatus,
            notes = auditNotes,
            exportTimestampUtc = getUtcTimestampIso(),
            geometricEstimatedSector = geometricEstimate,
            sectorVerificationStatus = verificationStatus
        )
    }

    private fun buildCsvFromRecords(records: List<ExoFopCtoiRecord>): String {
        val sb = StringBuilder()
        val nowIso = getUtcTimestampIso()

        sb.appendLine("# ==========================================================================================")
        sb.appendLine("# NASA EXOPLANET ARCHIVE / TESS FOLLOW-UP OBSERVING PROGRAM (ExoFOP-TESS)")
        sb.appendLine("# INTERNAL RESEARCH TABLE — NOT FOR CTOI SUBMISSION")
        sb.appendLine("# Format: SYNTHESIS internal CSV; official compatibility not verified")
        sb.appendLine("# Reduction Engine: SYNTHESIS Space Science OS (XILON Autonomous Inversion & SPARK Pipeline)")
        sb.appendLine("# Export software: ${com.synthesis.AppBuildIdentity.current.label()}")
        sb.appendLine("# Exported At (UTC): $nowIso")
        sb.appendLine("# Total Records: ${records.size}")
        sb.appendLine("# Coordinate Reference Frame: ICRS J2000 (Equatorial) / IAU 1958 (Galactic)")
        sb.appendLine("# Timing Baseline: See EPOCH_TIME_SCALE column (BJD_TDB only when explicitly verified)")
        sb.appendLine("# ==========================================================================================")

        sb.appendLine(
            listOf(
                "TIC_ID",
                "TARGET_NAME",
                "SECTOR",
                "RA_DEG",
                "DEC_DEG",
                "RA_SEXAGESIMAL",
                "DEC_SEXAGESIMAL",
                "GAL_L_DEG",
                "GAL_B_DEG",
                "EPOCH_BJD_TDB",
                "EPOCH_BTJD",
                "EPOCH_TIME_SCALE",
                "PERIOD_DAYS",
                "DURATION_HOURS",
                "DURATION_DAYS",
                "DEPTH_PPM",
                "DEPTH_PERCENT",
                "SNR_SIGMA",
                "PLANET_RADIUS_REARTH",
                "PLANET_RADIUS_RJUP",
                "PLANET_MASS_MEARTH",
                "SEMI_MAJOR_AXIS_AU",
                "TEQ_K",
                "SURFACE_GRAVITY_G",
                "BULK_DENSITY_GCM3",
                "HABITABLE_ZONE",
                "CTOI_DISPOSITION",
                "SUBMISSION_READY",
                "VERDICT_TITLE",
                "ARCHIVAL_STATUS",
                "NOTES",
                "EXPORT_TIMESTAMP_UTC"
            ).joinToString(",")
        )

        for (r in records) {
            val row = listOf(
                r.ticId?.toString() ?: "",
                escapeCsv(r.targetName),
                escapeCsv(r.sector),
                r.raDeg?.let { String.format(Locale.US, "%.6f", it) } ?: "",
                r.decDeg?.let { String.format(Locale.US, "%.6f", it) } ?: "",
                escapeCsv(r.raSexagesimal),
                escapeCsv(r.decSexagesimal),
                r.galacticLongitudeDeg?.let { String.format(Locale.US, "%.4f", it) } ?: "",
                r.galacticLatitudeDeg?.let { String.format(Locale.US, "%.4f", it) } ?: "",
                r.epochBjdTdb?.let { String.format(Locale.US, "%.5f", it) } ?: "",
                r.epochBtjd?.let { String.format(Locale.US, "%.4f", it) } ?: "",
                escapeCsv(r.epochTimeScale),
                r.orbitalPeriodDays?.let { String.format(Locale.US, "%.6f", it) } ?: "",
                r.transitDurationHours?.let { String.format(Locale.US, "%.3f", it) } ?: "",
                r.transitDurationDays?.let { String.format(Locale.US, "%.5f", it) } ?: "",
                r.depthPpm?.let { String.format(Locale.US, "%.1f", it) } ?: "",
                r.depthPercent?.let { String.format(Locale.US, "%.4f", it) } ?: "",
                r.signalToNoiseRatio?.let { String.format(Locale.US, "%.2f", it) } ?: "",
                r.planetRadiusEarth?.let { String.format(Locale.US, "%.2f", it) } ?: "",
                r.planetRadiusJupiter?.let { String.format(Locale.US, "%.3f", it) } ?: "",
                r.planetMassEarth?.let { String.format(Locale.US, "%.2f", it) } ?: "",
                r.semiMajorAxisAu?.let { String.format(Locale.US, "%.4f", it) } ?: "",
                r.equilibriumTempK?.let { String.format(Locale.US, "%.1f", it) } ?: "",
                r.surfaceGravityG?.let { String.format(Locale.US, "%.2f", it) } ?: "",
                r.bulkDensityGcm3?.let { String.format(Locale.US, "%.3f", it) } ?: "",
                if (r.isHabitableZone) "TRUE" else "FALSE",
                r.ctoiDisposition,
                "FALSE",
                escapeCsv(r.verdictTitle),
                escapeCsv(r.archivalStatus),
                escapeCsv(r.notes ?: ""),
                r.exportTimestampUtc
            )
            sb.appendLine(row.joinToString(","))
        }

        return sb.toString()
    }

    private suspend fun resolveIcrsCoordinatesOrNull(entity: XilonDiscoveryEntity): Pair<Double, Double>? {
        if (astrometryEngine.hasValidIcrsCoordinates(entity.raDeg, entity.decDeg)) {
            return Pair(entity.raDeg!!, entity.decDeg!!)
        }

        val cleanTic = entity.ticId.replace("TIC", "", ignoreCase = true).trim()

        // 1. Check PureTicEntity stored coordinates if present and non-zero
        val pureStar = pureTicDao.getByTicId(cleanTic)
        if (pureStar != null && astrometryEngine.hasValidIcrsCoordinates(pureStar.raDeg, pureStar.decDeg)) {
            return Pair(pureStar.raDeg!!, pureStar.decDeg!!)
        }

        // 2. Delegate to canonical ICRS coordinate resolver (returns null if TIC is unknown)
        return astrometryEngine.resolveCanonicalIcrsCoordinatesOrNull(cleanTic, entity.raDeg, entity.decDeg)
    }

    private fun escapeCsv(value: String): String {
        return if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    private fun getUtcTimestampIso(): String {
        val df = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return df.format(Date())
    }
}
