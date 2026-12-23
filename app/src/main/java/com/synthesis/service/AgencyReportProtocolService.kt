package com.synthesis.service

import com.synthesis.domain.model.exoplanet.LiveObservationSession
import com.synthesis.engine.exoplanet.BayesianUncertaintyEngine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.ln

/**
 * Generates compliance reports for NASA Exoplanet Science Institute (NExScI / TFOPWG SG1),
 * IVOA VOTable v1.4, and IVOA VOEvent v2.0 with real derived uncertainties and zero
 * fabricated airmass or probability constants.
 */
@Singleton
class AgencyReportProtocolService @Inject constructor(
    private val bayesianUncertaintyEngine: BayesianUncertaintyEngine
) {

    fun generateGroundTfopDiagnostic(session: LiveObservationSession): String {
        require(session.isGroundSubmissionEligible) { "Ground observation origin and metadata required" }
        return generateNasaTfopReport(session)
    }

    fun generateNasaTfopReport(session: LiveObservationSession): String {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val nowIso = dateFormat.format(Date())

        // SYN-126: Reject out-of-domain depths instead of silently clamping
        val depthValid = session.isTransitDetected && session.measuredDepthPpm.isFinite() && session.measuredDepthPpm >= 0.0 && session.measuredDepthPpm < 1_000_000.0
        val depthFrac = if (depthValid) session.measuredDepthPpm / 1_000_000.0 else Double.NaN
        val depthMag = if (depthValid && depthFrac > 0.0) -2.5 * kotlin.math.ln1p(-depthFrac) / ln(10.0) else if (depthValid) 0.0 else Double.NaN

        // SYN-133: Filter valid photometric points BEFORE reporting exported count
        val validPoints = session.dataPoints.filter { pt ->
            val timeOut = if (session.timeScale == com.synthesis.domain.model.exoplanet.PhotometricTimeScale.RELATIVE_MINUTES) {
                pt.minuteOffset
            } else {
                pt.bjdTime
            }
            pt.relativeFlux.isFinite() && pt.relativeFlux > 0.0 && timeOut.isFinite() &&
                (session.timeScale == com.synthesis.domain.model.exoplanet.PhotometricTimeScale.RELATIVE_MINUTES || timeOut > 2_400_000.0)
        }

        val inTransitPts = if (depthValid && depthFrac > 0.0) {
            validPoints.count { it.relativeFlux < (1.0 - (depthFrac * 0.5)) }
        } else 0

        // SYN-127: Track explicitly whether reduced chi2 was provided instead of treating missing chi2 as consistency=1
        val hasChi2 = session.chiSquaredPerDof.isFinite() && session.chiSquaredPerDof > 0.0
        // No measured model-comparison delta chi-squared in this session.
        val bayes = bayesianUncertaintyEngine.estimatePosteriorUncertainty(
            dataPointsCount = validPoints.size,
            inTransitPointsCount = inTransitPts,
            transitDepthPpm = if (depthValid) session.measuredDepthPpm else 0.0,
            transitDurationHours = session.expectedDurationMinutes / 60.0
        )

        // SYN-129: Use mid-transit timing error (timingErrorDays), NEVER periodErrorDays, for MID_TRANSIT_EPOCH
        val timingErrStr = if (bayes.timingErrorDays.isFinite() && bayes.timingErrorDays > 0.0) {
            String.format(Locale.US, "+/- %.5f d", bayes.timingErrorDays)
        } else {
            "(N/A)"
        }
        val compLabel = session.comparisonStarName.ifBlank { "N/A" }
        val compMagStr = session.comparisonStarMag?.let { String.format(Locale.US, "%.3f", it) } ?: "N/A"
        val checkLabel = session.checkStarName.ifBlank { "N/A" }
        val checkMagStr = session.checkStarMag?.let { String.format(Locale.US, "%.3f", it) } ?: "N/A"
        val derivedRpStr = session.measuredRadiusEarth?.takeIf { it.isFinite() && it > 0.0 }?.let { rp ->
            "${String.format(Locale.US, "%.2f", rp)} +/- ${if (bayes.radiusErrorEarth.isFinite()) String.format(Locale.US, "%.2f", bayes.radiusErrorEarth) else "N/A"} R_Earth"
        } ?: "N/A (host R* unknown)"
        val hasDetectedEvent = session.isTransitDetected && depthValid && session.measuredDepthPpm > 0.0 && session.signalToNoiseRatio.isFinite() && session.signalToNoiseRatio > 0.0
        val hasAbsoluteEpoch = session.timeScale == com.synthesis.domain.model.exoplanet.PhotometricTimeScale.BJD_TDB &&
            session.calculatedMidTransitBjd.isFinite() && session.calculatedMidTransitBjd > 2_400_000.0
        val midTransitStr = when {
            !hasDetectedEvent -> "N/A (no transit event detected)"
            hasAbsoluteEpoch -> "${String.format(Locale.US, "%.5f", session.calculatedMidTransitBjd)} $timingErrStr"
            else -> "N/A (relative time axis; no absolute fitted BJD epoch)"
        }

        // SYN-130: Only use model midpoint when fitted epoch exists; otherwise mark residual model as uncentered/N/A
        val firstPt = validPoints.firstOrNull()
        val midOffsetMin: Double? = if (hasDetectedEvent && firstPt != null && hasAbsoluteEpoch) {
            firstPt.minuteOffset + (session.calculatedMidTransitBjd - firstPt.bjdTime) * 1440.0
        } else {
            null
        }
        val timeColHeader = session.timeScale.label

        val sb = StringBuilder()
        sb.appendLine("################################################################################")
        sb.appendLine("# NASA EXOPLANET ARCHIVE / TESS FOLLOW-UP OBSERVING PROGRAM (TFOP)")
        sb.appendLine("# WORKING GROUP SUBGROUP 1 (TFOPWG SG1) - SEEING-LIMITED TRANSIT PHOTOMETRY LOG")
        sb.appendLine("# DIAGNOSTIC TFOP-STYLE REPORT (NOT VALIDATED FOR SUBMISSION)")
        sb.appendLine("# OBSERVATION_ORIGIN   : ${session.effectivePhotometricOrigin.name}")
        sb.appendLine("# ORIGIN_AUTHENTICATED : NO (local provenance label or observer declaration only)")
        sb.appendLine("# Engine: SYNTHESIS On-Device Photometry Pipeline")
        sb.appendLine("# EXPORT_SOFTWARE: ${com.synthesis.AppBuildIdentity.current.label()}")
        sb.appendLine("################################################################################")
        sb.appendLine("# REPORT_GENERATED_UTC : $nowIso")
        sb.appendLine("# TARGET_IDENTIFIER    : ${session.reportedCandidateName.ifBlank { "N/A" }}")
        sb.appendLine("# HOST_STAR_TIC_ID     : ${session.reportedHostStar.ifBlank { "N/A" }}")
        sb.appendLine("# SOURCE_IDENTITY_STATUS: ${session.sourceIdentity.effectiveStatus.name}")
        if (session.sourceIdentity.isUnverifiedVision) {
            sb.appendLine("# FITS_OBJECT_INTENDED  : ${session.sourceIdentity.intendedFitsObject?.replace(Regex("[\\p{Cntrl}]"), " ") ?: "N/A"} (metadata only, not measured source)")
        }
        sb.appendLine("# OBSERVER_NAME        : ${session.observerName.ifBlank { "N/A" }}")
        sb.appendLine("# AAVSO_OBSERVER_CODE  : ${session.aavsoObserverCode.ifBlank { "UNASSIGNED" }}")
        sb.appendLine("# OBSERVATORY_FACILITY : ${session.observatoryLocation.ifBlank { "N/A" }}")
        sb.appendLine("# TELESCOPE_APERTURE_M : ${session.telescopeSpecs.ifBlank { "N/A" }}")
        sb.appendLine("# DETECTOR_SYSTEM      : ${session.cameraModel.ifBlank { "N/A" }}")
        sb.appendLine("# OPTICAL_FILTER_PASS  : ${session.filterBand.ifBlank { "N/A" }}")
        sb.appendLine("# COMPARISON_ENSEMBLE  : Ref=$compLabel (V=$compMagStr), Chk=$checkLabel (V=$checkMagStr)")
        sb.appendLine("# DATA_VERIFICATION    : ${if (session.isRealImportedData) "EMPIRICAL OBSERVATIONAL PHOTOMETRY" else "SYNTHETIC BENCHMARK MODEL (NON-OBSERVATIONAL)"}")
        sb.appendLine("# TIME_SCALE           : $timeColHeader")
        sb.appendLine("#-------------------------------------------------------------------------------")
        sb.appendLine("# ESTIMATED ASTROPHYSICAL & A-PRIORI PARAMETERS:")
        sb.appendLine("# MID_TRANSIT_EPOCH    : $midTransitStr")
        sb.appendLine("# TRANSIT_DEPTH_PPM    : ${if (depthValid) "${String.format(Locale.US, "%.1f", session.measuredDepthPpm)} +/- ${(bayes.depthErrorPpm.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.1f", it) } ?: "N/A")} ppm" else "INVALID_OUT_OF_DOMAIN"}")
        sb.appendLine("# TRANSIT_DEPTH_MILLIMAG: ${if (depthMag.isFinite()) "${String.format(Locale.US, "%.2f", abs(depthMag) * 1000.0)} mmag" else "INVALID_OUT_OF_DOMAIN"}")
        // SYN-131: Explicitly label expectedDurationMinutes as a-priori/assumed duration
        sb.appendLine("# A_PRIORI_DURATION_HRS: ${String.format(Locale.US, "%.3f", session.expectedDurationMinutes / 60.0)} hrs (${String.format(Locale.US, "%.1f", session.expectedDurationMinutes)} min) [a-priori / assumed, not fitted]")
        sb.appendLine("# DERIVED_RP_REARTH    : $derivedRpStr")
        sb.appendLine("# SIGNAL_TO_NOISE_SNR  : ${String.format(Locale.US, "%.2f", session.signalToNoiseRatio)} [screening statistic, not a null z-score]")
        sb.appendLine("# GOODNESS_OF_FIT_CHI2 : ${if (hasChi2) String.format(Locale.US, "%.3f", session.chiSquaredPerDof) else "UNKNOWN (not computed)"}")
        sb.appendLine("# BIC_POSTERIOR_APPROX : N/A (no matched flat and transit fits; not a planet probability)")
        sb.appendLine("# BAYES_FACTOR_B10     : N/A (no matched flat and transit fits)")
        sb.appendLine("# CALIBRATED_BLS_FAP   : UNAVAILABLE (no independently validated null ensemble)")
        sb.appendLine("# SURVEY_FAP           : UNAVAILABLE (no independently validated null ensemble)")
        sb.appendLine("# SCREENING_SCOPE      : Internal threshold screen only; no calibrated significance or planet probability")
        // SYN-132: Separate internal pipeline screening verdict from official ExoFOP/TFOPWG disposition
        val internalVerdict = when {
            !session.isRealImportedData -> "SYNTHETIC_MODEL (NON-OBSERVATIONAL - DO NOT SUBMIT)"
            !depthValid -> "INVALID_INPUT_DEPTH"
            hasChi2 && session.isTransitDetected && depthFrac > 0.0 && session.signalToNoiseRatio.isFinite() && session.signalToNoiseRatio >= 7.1 && validPoints.size >= 10 ->
                "PROVISIONAL_SIGNAL_REVIEW (UNCALIBRATED; REQUIRES INDEPENDENT VETTING)"
            else -> "INSUFFICIENT_OR_NEEDS_FOLLOWUP"
        }
        sb.appendLine("# INTERNAL_SCREENING   : $internalVerdict")
        sb.appendLine("# TFOPWG_DISPOSITION   : ${if (session.isRealImportedData) "UNKNOWN_NO_OFFICIAL_STATUS_FETCHED" else "SYNTHETIC_MODEL (NON-OBSERVATIONAL - DO NOT SUBMIT)"}")
        sb.appendLine("# TOTAL_EXPORTED_POINTS: ${validPoints.size} (input=${session.dataPoints.size})")
        sb.appendLine("#-------------------------------------------------------------------------------")
        sb.appendLine("# COLUMN DESCRIPTIONS:")
        sb.appendLine("# TIME_AXIS            : $timeColHeader")
        sb.appendLine("# REL_FLUX             : Normalized relative flux (target / comparison ensemble)")
        sb.appendLine("# FLUX_ERR             : 1-sigma standard photometric flux error")
        sb.appendLine("# RESIDUAL             : Difference between observation and reference model (N/A if uncentered)")
        sb.appendLine("# AIRMASS              : Atmospheric airmass sec(z) (N/A if altitude telemetry not recorded)")
        sb.appendLine("#-------------------------------------------------------------------------------")
        sb.appendLine("$timeColHeader,REL_FLUX,FLUX_ERR,RESIDUAL,AIRMASS")

        validPoints.forEach { pt ->
            val residualStr = if (hasDetectedEvent && midOffsetMin != null) {
                val expectedModelFlux = calculateModelTransitFlux(pt.minuteOffset, midOffsetMin, session.expectedDurationMinutes, session.measuredDepthPpm)
                String.format(Locale.US, "%+.5f", pt.relativeFlux - expectedModelFlux)
            } else if (!hasDetectedEvent) {
                String.format(Locale.US, "%+.5f", pt.relativeFlux - 1.0)
            } else {
                "N/A"
            }
            val timeOut = if (session.timeScale == com.synthesis.domain.model.exoplanet.PhotometricTimeScale.RELATIVE_MINUTES) {
                pt.minuteOffset
            } else {
                pt.bjdTime
            }
            val errStr = if (pt.fluxError.isFinite() && pt.fluxError > 0.0) {
                String.format(Locale.US, "%.5f", pt.fluxError)
            } else {
                "N/A"
            }
            sb.appendLine(
                String.format(
                    Locale.US,
                    "%.6f,%.5f,%s,%s,N/A",
                    timeOut,
                    pt.relativeFlux,
                    errStr,
                    residualStr
                )
            )
        }

        sb.appendLine("# END_OF_TFOPWG_SUBMISSION_FILE")
        return sb.toString()
    }

    fun generateVoTableXml(session: LiveObservationSession): String {
        val sb = StringBuilder()
        val rpVoValue = session.measuredRadiusEarth?.takeIf { it.isFinite() && it > 0.0 }?.let {
            String.format(Locale.US, "%.2f", it)
        } ?: "NaN"
        val safeCandidate = escapeXml(session.reportedCandidateName)
        val safeHost = escapeXml(session.reportedHostStar)
        val resourceName = if (session.sourceIdentity.isUnverifiedVision) "UNVERIFIED_VISION_SOURCE" else safeCandidate
        val safeObserver = escapeXml(session.observerName.takeIf { session.isGroundSubmissionEligible }.orEmpty())
        val safeTimeField = escapeXml(session.timeScale.label)
        val timeUnit = if (session.timeScale == com.synthesis.domain.model.exoplanet.PhotometricTimeScale.RELATIVE_MINUTES) "min" else "d"
        sb.appendLine("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
        sb.appendLine("<VOTABLE version=\"1.4\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" xmlns=\"http://www.ivoa.net/xml/VOTable/v1.4\">")
        sb.appendLine("  <DESCRIPTION>SYNTHESIS Exoplanet Photometric Time-Series Protocol - VOTable 1.4 format (schema validation not asserted)</DESCRIPTION>")
        sb.appendLine("  <RESOURCE name=\"$resourceName\">")
        sb.appendLine("    <TABLE name=\"photometry_series\">")
        com.synthesis.AppBuildIdentity.current.fields().forEach { (k,v) ->
            sb.appendLine("      <PARAM name=\"exporter_$k\" datatype=\"char\" arraysize=\"*\" value=\"${escapeXml(v ?: "UNKNOWN")}\"/>")
        }
        sb.appendLine("      <PARAM name=\"target\" datatype=\"char\" arraysize=\"*\" value=\"$safeCandidate\"/>")
        sb.appendLine("      <PARAM name=\"host_star\" datatype=\"char\" arraysize=\"*\" value=\"$safeHost\"/>")
        sb.appendLine("      <PARAM name=\"source_identity_status\" datatype=\"char\" arraysize=\"*\" value=\"${session.sourceIdentity.effectiveStatus.name}\"/>")
        session.sourceIdentity.intendedFitsObject?.let {
            sb.appendLine("      <PARAM name=\"fits_object_intended_target\" datatype=\"char\" arraysize=\"*\" value=\"${escapeXml(it.replace(Regex("[\\p{Cntrl}]"), " "))}\"/>")
        }
        sb.appendLine("      <PARAM name=\"observer\" datatype=\"char\" arraysize=\"*\" value=\"$safeObserver\"/>")
        session.archiveDataUri?.let {
            sb.appendLine("      <PARAM name=\"archive_data_uri\" datatype=\"char\" arraysize=\"*\" value=\"${escapeXml(it)}\"/>")
        }
        sb.appendLine("      <PARAM name=\"observation_origin\" datatype=\"char\" arraysize=\"*\" value=\"${session.effectivePhotometricOrigin.name}\"/>")
        sb.appendLine("      <PARAM name=\"time_origin\" datatype=\"char\" arraysize=\"*\" value=\"${escapeXml(session.timeOriginNote)}\"/>")
        sb.appendLine("      <PARAM name=\"data_authenticity\" datatype=\"char\" arraysize=\"*\" value=\"${if (session.isRealImportedData) "EMPIRICAL" else "SYNTHETIC_NON_OBSERVATIONAL"}\"/>")
        sb.appendLine("      <PARAM name=\"transit_depth_ppm\" datatype=\"float\" unit=\"ppm\" value=\"${(session.measuredDepthPpm.takeIf { session.isTransitDetected && it.isFinite() && it in 0.0..<1_000_000.0 }?.let { String.format(Locale.US, "%.1f", it) } ?: "NaN")}\"/>")
        sb.appendLine("      <PARAM name=\"transit_snr\" datatype=\"float\" value=\"${(session.signalToNoiseRatio.takeIf { session.isTransitDetected && it.isFinite() && it >= 0.0 }?.let { String.format(Locale.US, "%.2f", it) } ?: "NaN")}\"/>")
        sb.appendLine("      <PARAM name=\"radius_earth\" datatype=\"float\" unit=\"R_earth\" value=\"$rpVoValue\"/>")
        sb.appendLine("      <FIELD name=\"$safeTimeField\" datatype=\"double\" unit=\"$timeUnit\" ucd=\"time.epoch\"/>")
        sb.appendLine("      <FIELD name=\"REL_FLUX\" datatype=\"float\" unit=\"\" ucd=\"phot.flux;arith.ratio\"/>")
        sb.appendLine("      <FIELD name=\"FLUX_ERR\" datatype=\"float\" unit=\"\" ucd=\"stat.error;phot.flux\"/>")
        sb.appendLine("      <DATA>")
        sb.appendLine("        <TABLEDATA>")
        session.dataPoints.forEach { pt ->
            if (!pt.relativeFlux.isFinite() || pt.relativeFlux <= 0.0) return@forEach
            val timeOut = if (session.timeScale == com.synthesis.domain.model.exoplanet.PhotometricTimeScale.RELATIVE_MINUTES) {
                pt.minuteOffset
            } else {
                pt.bjdTime
            }
            if (!timeOut.isFinite() || (timeUnit == "d" && timeOut <= 0.0)) return@forEach
            val errVal = if (pt.fluxError.isFinite() && pt.fluxError > 0.0) String.format(Locale.US, "%.5f", pt.fluxError) else "NaN"
            sb.appendLine("          <TR><TD>${String.format(Locale.US, "%.6f", timeOut)}</TD><TD>${String.format(Locale.US, "%.5f", pt.relativeFlux)}</TD><TD>$errVal</TD></TR>")
        }
        sb.appendLine("        </TABLEDATA>")
        sb.appendLine("      </DATA>")
        sb.appendLine("    </TABLE>")
        sb.appendLine("  </RESOURCE>")
        sb.appendLine("</VOTABLE>")
        return sb.toString()
    }

    internal fun calculateModelTransitFlux(minuteOffset: Double, midOffsetMin: Double, durationMin: Double, depthPpm: Double): Double {
        if (!durationMin.isFinite() || !depthPpm.isFinite() || durationMin <= 0.0 || depthPpm <= 0.0 || depthPpm >= 1_000_000.0) return 1.0
        val halfDuration = durationMin / 2.0
        // SYN-134: Avoid IllegalArgumentException when 0 < durationMin < 2.0 (halfDuration < 1.0)
        val ingressDuration = (durationMin * 0.15).coerceIn(0.0, halfDuration)

        val distFromMid = abs(minuteOffset - midOffsetMin)
        if (distFromMid > halfDuration) return 1.0

        val depthFraction = depthPpm / 1_000_000.0
        val flatBottomBoundary = (halfDuration - ingressDuration).coerceAtLeast(0.0)

        return if (distFromMid <= flatBottomBoundary || ingressDuration <= 0.0) {
            1.0 - depthFraction
        } else {
            val slopeFraction = ((halfDuration - distFromMid) / ingressDuration).coerceIn(0.0, 1.0)
            1.0 - (depthFraction * slopeFraction)
        }
    }

    /**
     * Generates an IVOA VOEvent v2.0 XML packet.
     * SYN-135: Omits uncalibrated heuristic probability from `<Inference>`.
     * SYN-136: Keeps report generation timestamp (`<Who><Date>`) distinct from observation epoch (`<WhereWhen><Time>`).
     * SYN-137: Requires explicit provenance and role (`"observation"`, `"prediction"`, `"utility"`, `"test"`).
     */
    fun generateVoEventXml(
        targetName: String,
        hostStar: String,
        raDeg: Double,
        decDeg: Double,
        transitEpochBjd: Double,
        periodDays: Double,
        depthPpm: Double,
        snrSigma: Double,
        planetRadiusEarth: Double,
        observerName: String = "SYNTHESIS Photometry Client",
        role: String = "test",
        provenance: String = "UNVERIFIED_CLIENT_ANALYSIS",
        observationTimeIso: String? = null,
        observatoryLocationId: String? = null
    ): String {
        require(raDeg.isFinite() && raDeg in 0.0..360.0 && decDeg.isFinite() && decDeg in -90.0..90.0) {
            "Invalid ICRS coordinates for VOEvent: ra=$raDeg, dec=$decDeg"
        }
        val allowedRoles = setOf("observation", "prediction", "utility", "test")
        val safeRole = if (role in allowedRoles) role else "test"
        val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val reportGeneratedIso = dateFormat.format(Date())
        // A BJD_TDB value is barycentric dynamical time, not an observed UTC clock time.
        // Publish an STC time only with explicit offset and observatory origin supplied by the caller.
        val obsIso = observationTimeIso?.takeIf { it.isNotBlank() }?.let {
            requireNotNull(runCatching { java.time.OffsetDateTime.parse(it.trim()).toInstant().toString() }.getOrNull()) {
                "Explicit observation time must be ISO-8601 with a UTC offset"
            }
        }
        val observatory = observatoryLocationId?.trim()?.takeIf { it.isNotEmpty() }?.also {
            require(it.length <= 128 && it.none(Char::isISOControl)) { "Invalid observatory identifier" }
        }
        val hasStcTime = obsIso != null && observatory != null
        val eventId = "SYNTHESIS_TRANSIT_${System.currentTimeMillis()}"

        val safeObserver = escapeXml(observerName)
        val safeTarget = escapeXml(targetName)
        val safeHost = escapeXml(hostStar)
        val safeProvenance = escapeXml(provenance)
        val sb = StringBuilder()
        sb.appendLine("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
        sb.appendLine("<voe:VOEvent xmlns:voe=\"http://www.ivoa.net/xml/VOEvent/v2.0\"")
        sb.appendLine("  xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"")
        sb.appendLine("  version=\"2.0\" role=\"$safeRole\"")
        sb.appendLine("  ivorn=\"ivo://synthesis.space/transits#$eventId\">")
        sb.appendLine("  <Who>")
        sb.appendLine("    <Author>")
        sb.appendLine("      <contactName>$safeObserver</contactName>")
        sb.appendLine("    </Author>")
        sb.appendLine("    <Date>$reportGeneratedIso</Date>")
        sb.appendLine("  </Who>")
        sb.appendLine("  <What>")
        sb.appendLine("    <Group name=\"AstrophysicalParameters\">")
        com.synthesis.AppBuildIdentity.current.fields().forEach { (k,v) ->
            sb.appendLine("      <Param name=\"exporter_$k\" value=\"${escapeXml(v ?: "UNKNOWN")}\"/>")
        }
        sb.appendLine("      <Param name=\"Target\" value=\"$safeTarget\" ucd=\"meta.id;src\"/>")
        sb.appendLine("      <Param name=\"HostStar\" value=\"$safeHost\" ucd=\"meta.id;src\"/>")
        sb.appendLine("      <Param name=\"DataProvenance\" value=\"$safeProvenance\" ucd=\"meta.note\"/>")
        transitEpochBjd.takeIf { it.isFinite() && it > 2_400_000.0 }?.let {
            sb.appendLine("      <Param name=\"TransitEpochBjd\" value=\"${String.format(Locale.US, "%.8f", it)}\" unit=\"d\" ucd=\"time.epoch\"/>")
        }
        sb.appendLine("      <Param name=\"IcrsRightAscension\" value=\"${String.format(Locale.US, "%.6f", raDeg)}\" unit=\"deg\"/>")
        sb.appendLine("      <Param name=\"IcrsDeclination\" value=\"${String.format(Locale.US, "%.6f", decDeg)}\" unit=\"deg\"/>")
        sb.appendLine("      <Param name=\"ObservationTimeStatus\" value=\"${if (hasStcTime) "EXPLICIT_UTC_TOPOCENTRIC" else "UNAVAILABLE_WITH_OBSERVATORY_PROVENANCE"}\"/>")
        sb.appendLine("      <Param name=\"Period\" value=\"${if (periodDays.isFinite() && periodDays > 0.0) String.format(Locale.US, "%.5f", periodDays) else "NaN"}\" unit=\"d\" ucd=\"time.period\"/>")
        sb.appendLine("      <Param name=\"TransitDepth\" value=\"${if (depthPpm.isFinite() && depthPpm >= 0.0) String.format(Locale.US, "%.1f", depthPpm) else "NaN"}\" unit=\"ppm\" ucd=\"phot.flux;arith.ratio\"/>")
        sb.appendLine("      <Param name=\"SignalToNoise\" value=\"${if (snrSigma.isFinite()) String.format(Locale.US, "%.2f", snrSigma) else "NaN"}\" ucd=\"stat.snr\"/>")
        val radiusStr = if (planetRadiusEarth.isFinite() && planetRadiusEarth > 0.0) String.format(Locale.US, "%.2f", planetRadiusEarth) else "NaN"
        sb.appendLine("      <Param name=\"DerivedRadius\" value=\"$radiusStr\" unit=\"R_earth\" ucd=\"phys.size.radius\"/>")
        sb.appendLine("    </Group>")
        sb.appendLine("  </What>")
        sb.appendLine("  <WhereWhen>")
        if (hasStcTime) {
            sb.appendLine("    <ObsDataLocation>")
            sb.appendLine("      <ObservatoryLocation id=\"${escapeXml(observatory.orEmpty())}\"/>")
            sb.appendLine("      <ObservationLocation>")
            sb.appendLine("        <AstroCoordSystem id=\"UTC-ICRS-TOPO\"/>")
            sb.appendLine("        <AstroCoords coord_system_id=\"UTC-ICRS-TOPO\">")
            sb.appendLine("          <Time unit=\"s\">")
            sb.appendLine("            <TimeInstant><ISOTime>$obsIso</ISOTime></TimeInstant>")
            sb.appendLine("          </Time>")
            sb.appendLine("        </AstroCoords>")
            sb.appendLine("      </ObservationLocation>")
            sb.appendLine("    </ObsDataLocation>")
        } else {
            sb.appendLine("    <Description>Observation time and reference position not jointly established; STC time omitted.</Description>")
        }
        sb.appendLine("  </WhereWhen>")
        sb.appendLine("  <How>")
        sb.appendLine("    <Description>SYNTHESIS Photometric Transit Analysis Pipeline ($safeProvenance)</Description>")
        sb.appendLine("  </How>")
        sb.appendLine("  <Why>")
        sb.appendLine("    <Inference relation=\"candidate\">")
        sb.appendLine("      <Concept>Exoplanet.TransitCandidate</Concept>")
        sb.appendLine("      <Description>Photometric transit candidate evaluated at SNR = ${String.format(Locale.US, "%.2f", snrSigma)} sigma (uncalibrated probability omitted).</Description>")
        sb.appendLine("    </Inference>")
        sb.appendLine("  </Why>")
        sb.appendLine("</voe:VOEvent>")
        return sb.toString()
    }

    private fun escapeXml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
