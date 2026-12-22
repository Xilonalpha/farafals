package com.synthesis.service
import com.synthesis.engine.xilon.TessEbSnapshot

import com.synthesis.engine.xilon.vettingTic
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.synthesis.domain.model.xilon.MastPhotometryPoint
import com.synthesis.domain.model.xilon.XilonDetectionResult
import com.synthesis.engine.xilon.RealFitsBlsResult
import com.synthesis.engine.xilon.RealVettingAuditReport
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

data class ExportedVettingBundle(
    val pdfFile: File,
    val csvFile: File
)

/**
 * Generates an A4 ExoFOP-TESS style Vetting Sheet PDF (vector phase-folded curve, stellar &
 * transit metrics, Odd/Even, Secondary Eclipse, Gaia DR4/DR3 RUWE & neighbor dilution table, raw
 * FITS BLS metrics) plus a companion CSV file, sharable via Android FileProvider.
 */
@Singleton
class RealVettingPdfExporter @Inject constructor() {

    fun exportVettingBundle(
        context: Context,
        detection: XilonDetectionResult,
        vetting: RealVettingAuditReport?,
        fitsBls: RealFitsBlsResult?
    ): ExportedVettingBundle {
        val cleanTic = requireNotNull(vettingTic(detection.star.ticId)) { "Invalid TIC identifier" }
        require(fitsBls == null || vettingTic(fitsBls.ticId) == cleanTic) { "FITS target mismatch" }
        require(vetting == null || (vettingTic(vetting.ticId) == cleanTic &&
            vetting.sourceFitsUri == fitsBls?.dataUri && vetting.usedRawFitsData == (fitsBls != null))) { "Vetting target or data source mismatch" }

        val exportDir = File(context.cacheDir, "vetting_exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())
        val uniqueSuffix = java.util.UUID.randomUUID().toString()

        val pdfFile = File(exportDir, "ExoFOP_Vetting_TIC_${cleanTic}_${stamp}_$uniqueSuffix.pdf")
        val csvFile = File(exportDir, "ExoFOP_Vetting_TIC_${cleanTic}_${stamp}_$uniqueSuffix.csv")

        try {
            writePdf(pdfFile, cleanTic, detection, vetting, fitsBls)
            writeCsv(csvFile, cleanTic, detection, vetting, fitsBls)
        } catch (e: Exception) {
            pdfFile.delete()
            csvFile.delete()
            throw e
        }

        return ExportedVettingBundle(pdfFile = pdfFile, csvFile = csvFile)
    }

    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }

    private fun writePdf(
        outFile: File,
        cleanTic: String,
        detection: XilonDetectionResult,
        vetting: RealVettingAuditReport?,
        fitsBls: RealFitsBlsResult?
    ) {
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create() // Standard A4 (72 dpi)
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(10, 25, 47)
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0, 102, 153)
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 41, 59)
            textSize = 9.0f
            typeface = Typeface.MONOSPACE
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(203, 213, 225)
            strokeWidth = 1f
        }

        val utcNow = SimpleDateFormat("yyyy-MM-dd HH:mm 'UTC'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())

        var y = 36f
        canvas.drawText("SINTESYS TESS VETTING SHEET • TIC $cleanTic", 32f, y, titlePaint)
        y += 14f
        canvas.drawText("Internal review only, no ExoFOP certification | $utcNow | Catalog: ${detection.archivalCrossMatch.canonicalName}", 32f, y, bodyPaint)
        y += 12f
        canvas.drawText("Export software: v${com.synthesis.AppBuildIdentity.current.versionName} (${com.synthesis.AppBuildIdentity.current.versionCode}) | ${com.synthesis.AppBuildIdentity.current.sourceState}", 32f, y, bodyPaint)
        y += 12f
        canvas.drawText("Git HEAD: ${com.synthesis.AppBuildIdentity.current.head ?: "UNKNOWN"}", 32f, y, bodyPaint)
        y += 12f
        canvas.drawText("ExoFOP URL: https://exofop.ipac.caltech.edu/tess/target.php?id=$cleanTic", 32f, y, bodyPaint)
        y += 8f
        canvas.drawLine(32f, y, 563f, y, linePaint)
        y += 16f

        // Section 1: Target & Transit Metrics with explicit per-observable provenance
        canvas.drawText("1. STELLAR AND TRANSIT PARAMETERS", 32f, y, sectionPaint)
        y += 14f
        val raStr = detection.star.ra?.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.5f°", it) } ?: "N/A"
        val decStr = detection.star.dec?.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.5f°", it) } ?: "N/A"
        val tMagStr = detection.star.tMag?.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.2f", it) } ?: "N/A"
        val teffStr = detection.star.teff?.takeIf { it.isFinite() && it > 0.0 }?.let { "${it.toInt()} K" } ?: "N/A"
        val rStarVal = detection.star.radiusSun?.takeIf { it.isFinite() && it > 0.0 }
        val rStarStr = rStarVal?.let { String.format(Locale.US, "%.3f R_sun", it) } ?: "N/A"

        val transitSourceTag = if (fitsBls != null) "Raw FITS BLS, skipped=${fitsBls.rejectedProducts.size}" else "Catalog/DV"
        val periodVal = if (fitsBls == null) detection.orbitalPeriodDays else if (fitsBls.hasUsableTransit) fitsBls.bestPeriodDays else Double.NaN
        val depthVal = if (fitsBls == null) detection.transitDepthPpm else if (fitsBls.hasUsableTransit) fitsBls.transitDepthPpm else Double.NaN
        val durVal = if (fitsBls == null) detection.transitDurationHours else if (fitsBls.hasUsableTransit) fitsBls.transitDurationHours else Double.NaN
        // Keep derived planetary radius strictly consistent with displayed depthVal & rStarVal
        val consistentRp = if (rStarVal != null && depthVal.isFinite() && depthVal > 0.0 && depthVal < 1e6) {
            com.synthesis.engine.physics.AstrophysicsConstants.earthRadiusFromTransitDepth(rStarVal, depthVal)
        } else {
            null
        }
        val rpStr = consistentRp?.takeIf { it.isFinite() && it > 0.0 }?.let { String.format(Locale.US, "%.2f R_earth", it) } ?: "N/A"

        canvas.drawText("ICRS Coords : RA=$raStr  Dec=$decStr  Sector=${fitsBls?.sectorLabel ?: detection.sector}", 32f, y, bodyPaint); y += 12f
        if (TessEbSnapshot.contains(cleanTic)) {
            canvas.drawText("TESS EB catalog match (Villanova). Check eclipses and harmonics.", 32f, y, bodyPaint)
            y += 12f
        }
        canvas.drawText("Host Star   : Tmag=$tMagStr  Teff=$teffStr  R*=$rStarStr [TIC/Gaia]", 32f, y, bodyPaint); y += 12f
        fun positive(v: Double, pattern: String) = if (v.isFinite() && v > 0.0) String.format(Locale.US, pattern, v) else "N/A"
        canvas.drawText("Transit     : P=${positive(periodVal, "%.5f")} d  Depth=${if (depthVal < 1e6) positive(depthVal, "%.1f") else "N/A"} ppm  Dur=${positive(durVal, "%.2f")} h  Rp(est)=$rpStr [$transitSourceTag]", 32f, y, bodyPaint); y += 12f
        if (fitsBls != null) {
            if (fitsBls.hasUsableTransit) {
                fitsBls.shape?.let { shape ->
                    canvas.drawText(String.format(Locale.US, "Box R2 %.3f | Wave R2 %.3f (k=%d) | Control hits %s | Review %s",
                        shape.boxR2, shape.waveR2, shape.harmonic, if (shape.hasControlCoverage) shape.controlEvents.toString() else "incomplete", shape.needsReview),32f,y,bodyPaint)
                    y += 12f
                }
                val px = fitsBls.pixelAudit
                val offsetLabel = px.offset?.let { String.format(Locale.US, "%.2f",it) } ?: "N/A"
                val pixelSummary = if (px.totalRows > 0)
                    "Events ${px.events} | Controls ${px.controlEvents} | Offset $offsetLabel px | Rows ${px.usableRows}/${px.totalRows}"
                else "Measurements unavailable"
                canvas.drawText("TESS pixels ${px.status} | $pixelSummary",32f,y,bodyPaint)
                y += 12f
                val check = fitsBls.sectorCheck
                canvas.drawText("Sectors ${check.details.mapNotNull { it.sector }.joinToString(",").ifBlank { check.sector?.toString() ?: "-" }} | ${check.status} | Supported/covered ${check.supported}/${check.covered} | Max control hits ${if (check.hasControlCoverage) check.control.toString() else "incomplete"}", 32f, y, bodyPaint)
                y += 12f
            }
            if (!fitsBls.hasUsableTransit) {
                canvas.drawText("FITS metrics unavailable | Supported epochs: ${fitsBls.distinctTransitEpochsCount}", 32f, y, bodyPaint)
            } else canvas.drawText("Raw FITS BLS: ${fitsBls.provenance} (${fitsBls.fluxColumnUsed}) | rows ${fitsBls.totalRawRows}/${fitsBls.acceptedBeforeBinning ?: "?"}/${fitsBls.validCadences} (raw/valid/BLS) | T0=${String.format(Locale.US, "%.4f", fitsBls.bestEpochBtjd)} BTJD | SDE=${String.format(Locale.US, "%.2f", fitsBls.blsSde)}", 32f, y, bodyPaint)
            y += 12f
        }
        y += 6f

        // Section 2: Anti-False-Positive Vetting
        canvas.drawText("2. QUANTITATIVE FALSE-POSITIVE VETTING AUDIT", 32f, y, sectionPaint)
        y += 14f
        if (vetting != null) {
            val contamStr = if (vetting.aperture42ContaminationRatio.isFinite()) {
                "${String.format(Locale.US, "%.2f", vetting.aperture42ContaminationRatio * 100.0)}%"
            } else {
                "N/A (unavailable)"
            }
            canvas.drawText("Overall     : [${vetting.overallStatus.name}] ${vetting.overallDisposition}", 32f, y, bodyPaint); y += 12f
            canvas.drawText("Gaia RUWE   : [${vetting.ruweStatus.name}] ${vetting.targetRuwe?.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.3f", it) } ?: "N/A"}", 32f, y, bodyPaint); y += 12f
            canvas.drawText("42\" Crowding: [${vetting.crowdingStatus.name}] Contam=$contamStr | CorrDepth=${vetting.dilutionCorrectedDepthPpm?.takeIf { it.isFinite() }?.toInt() ?: "N/A"} ppm", 32f, y, bodyPaint); y += 12f
            canvas.drawText("Odd vs Even : [${vetting.oddEvenStatus.name}] Delta=${vetting.oddEvenSigmaDiff?.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.2f sigma", it) } ?: "N/A"} (Odd=${vetting.oddDepthPpm?.takeIf { it.isFinite() }?.toInt() ?: "N/A"}, Even=${vetting.evenDepthPpm?.takeIf { it.isFinite() }?.toInt() ?: "N/A"} ppm)", 32f, y, bodyPaint); y += 12f
            canvas.drawText("Secondary   : [${vetting.secondaryStatus.name}] SNR=${vetting.secondarySnr?.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.2f sigma", it) } ?: "N/A"} (${vetting.secondaryDepthPpm?.let { String.format(Locale.US, "%.1f", it) } ?: "N/A"} +/- ${fitsBls?.secondaryErrorPpm?.let { String.format(Locale.US, "%.1f", it) } ?: "N/A"} ppm, depth >= 0)", 32f, y, bodyPaint); y += 12f
        } else {
            canvas.drawText("Vetting audit not run yet for this target.", 32f, y, bodyPaint); y += 12f
        }
        y += 8f

        // Section 3: Vector-drawn Phase-Folded Light Curve
        canvas.drawText("3. PHASE-FOLDED PHOTOMETRIC LIGHT CURVE [$transitSourceTag]", 32f, y, sectionPaint)
        y += 10f
        val plotPts = if (fitsBls == null) detection.lightCurveSample else if (fitsBls.hasUsableTransit) fitsBls.phaseFoldedPoints else emptyList()
        val phaseAxisUnit = when (if (fitsBls != null) com.synthesis.domain.model.xilon.PhaseUnit.ORBITAL_PHASE
            else detection.foldedPhotometry?.phaseUnit) {
            com.synthesis.domain.model.xilon.PhaseUnit.ORBITAL_PHASE -> "cycles"
            com.synthesis.domain.model.xilon.PhaseUnit.HOURS_FROM_MID_TRANSIT -> "h from mid-transit"
            else -> "unit unavailable"
        }
        drawLightCurveBox(canvas, plotPts, phaseAxisUnit,
            if (fitsBls != null || detection.foldedPhotometry != null) "relative flux delta" else "flux unit unavailable",
            32f, y, 531f, 165f)
        y += 182f

        // Section 4: Gaia DR4/DR3 Neighbor Table (within 60 arcsec)
        val allNeighbors = vetting?.neighborsWithin60Arcsec.orEmpty()
        val previewCount = ((798f - y - 29f) / 11.5f).toInt().coerceIn(0, allNeighbors.size)
        val neighbors = allNeighbors.subList(0, previewCount)
        canvas.drawText(
            "4. ESA GAIA ${allNeighbors.firstOrNull()?.gaiaRelease ?: "DR4/DR3"} NEIGHBORS WITHIN 60\" (showing ${neighbors.size} / ${allNeighbors.size} • TESS pixel = 21\")",
            32f, y, sectionPaint
        )
        y += 14f
        canvas.drawText(
            String.format(Locale.US, "%-20s %8s %7s %7s %7s %9s", "GAIA DR4/DR3 SOURCE_ID", "SEP(\")", "G_MAG", "DELTA_G", "RUWE", "F_NEIGH/F*"),
            32f, y, bodyPaint
        )
        y += 4f
        canvas.drawLine(32f, y, 563f, y, linePaint)
        y += 11f

        if (allNeighbors.isEmpty()) {
            canvas.drawText("No Gaia DR4/DR3 neighborhood records loaded.", 32f, y, bodyPaint)
        } else {
            for (n in neighbors) {
                val tag = if (n.isTargetStar) "*" else " "
                val line = String.format(
                    Locale.US,
                    "%s%-19s %8.2f %7.2f %+7.2f %7s %9.4f",
                    tag,
                    n.sourceId,
                    n.separationArcsec,
                    n.gMag,
                    n.deltaGMag,
                    n.ruwe?.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.2f", it) } ?: "N/A",
                    n.fluxRatio
                )
                canvas.drawText(line, 32f, y, bodyPaint)
                y += 11.5f
            }
            if (allNeighbors.size > previewCount) {
                canvas.drawText(
                    "${allNeighbors.size - previewCount} additional records follow in the PDF evidence.",
                    32f, y, bodyPaint
                )
            }
        }

        doc.finishPage(page)
        if (fitsBls != null || !vetting?.internationalCatalogs.isNullOrEmpty() || previewCount < allNeighbors.size) {
            var pageNumber = 2
            var evidence = doc.startPage(PdfDocument.PageInfo.Builder(595,842,pageNumber).create())
            var c = evidence.canvas
            c.drawText("TESS PHASE CHECKS • TIC $cleanTic",32f,42f,titlePaint)
            c.drawText(utcNow,32f,62f,bodyPaint)
            c.drawText("Individual FAP: UNAVAILABLE | Survey FAP: UNAVAILABLE",32f,80f,bodyPaint)
            c.drawText("No independently validated null ensemble. Internal scientific review only.",32f,96f,bodyPaint)
            var cursor = 116f
            val internationalLines = vetting?.internationalCatalogs.orEmpty().flatMap { item ->
                listOf("International catalog: ${item.catalog} | ${item.status}",
                    "Endpoint: ${item.endpoint}", "Checked UTC epoch ms: ${item.checkedAtMillis}",
                    "Positional screening only; not an identity or novelty confirmation.",
                    "Query: ${item.query}") + listOfNotNull(item.coverageNote) + item.rows
            }
            val lines = fitsBls?.let { evidenceLines(it) }.orEmpty().asSequence() +
                internationalLines.asSequence() + gaiaNeighborContinuation(allNeighbors, previewCount)
            for (line in lines) {
                var start = 0
                while (start < line.length) {
                    val n = bodyPaint.breakText(line,start,line.length,true,530f,null).coerceAtLeast(1)
                    val part = line.substring(start,start+n)
                    start += n
                    if (cursor > 804f) {
                        doc.finishPage(evidence)
                        pageNumber++
                        evidence = doc.startPage(PdfDocument.PageInfo.Builder(595,842,pageNumber).create())
                        c = evidence.canvas
                        c.drawText("TIC $cleanTic • continued ($pageNumber)",32f,42f,titlePaint)
                        cursor = 72f
                    }
                    c.drawText(part,32f,cursor,bodyPaint)
                    cursor += 14f
                }
                cursor += 5f
            }
            doc.finishPage(evidence)
        }
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()
    }

    private fun drawLightCurveBox(
        canvas: Canvas,
        points: List<MastPhotometryPoint>,
        phaseUnit: String,
        fluxUnit: String,
        left: Float,
        top: Float,
        width: Float,
        height: Float
    ) {
        val bgPaint = Paint().apply { color = Color.rgb(248, 250, 252) }
        val borderPaint = Paint().apply {
            color = Color.rgb(148, 163, 184)
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        val gridPaint = Paint().apply {
            color = Color.rgb(226, 232, 240)
            strokeWidth = 0.7f
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(14, 116, 144) }
        val modelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(220, 38, 38)
            strokeWidth = 1.6f
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(71, 85, 105)
            textSize = 7.8f
            typeface = Typeface.MONOSPACE
        }

        canvas.drawRect(left, top, left + width, top + height, bgPaint)
        canvas.drawRect(left, top, left + width, top + height, borderPaint)

        val validPoints = points.filter { it.phase.isFinite() && it.detrendedFlux.isFinite() }
        if (validPoints.size < 3) {
            canvas.drawText("No photometric time-series points loaded (run Raw FITS BLS or MAST DV scan).", left + 14f, top + height / 2f, textPaint)
            return
        }

        val sorted = validPoints.sortedBy { it.phase }
        val minP = sorted.first().phase
        val maxP = sorted.last().phase.let { if (it <= minP) minP + 1.0 else it }
        val allFlux = sorted.map { it.detrendedFlux } + sorted.mapNotNull { it.modelFlux?.takeIf { f -> f.isFinite() } }
        val minF = allFlux.minOrNull() ?: -0.01
        val maxF = allFlux.maxOrNull()?.let { if (it <= minF) minF + 0.01 else it } ?: 0.01
        val midF = (minF + maxF) / 2.0

        val leftPad = 56f
        val rightPad = 14f
        val topPad = 20f
        val bottomPad = 18f
        val plotW = width - leftPad - rightPad
        val plotH = height - topPad - bottomPad

        fun mapX(p: Double): Float = left + leftPad + (((p - minP) / (maxP - minP)) * plotW).toFloat()
        fun mapY(f: Double): Float = top + height - bottomPad - (((f - minF) / (maxF - minF)) * plotH).toFloat()

        // Numeric Y-axis ticks & grid lines
        listOf(maxF, midF, minF).forEach { yVal ->
            val yPos = mapY(yVal)
            canvas.drawLine(left + leftPad, yPos, left + width - rightPad, yPos, gridPaint)
            canvas.drawText(String.format(Locale.US, "%+.4f", yVal), left + 4f, yPos + 3f, textPaint)
        }

        // Data points
        for (pt in sorted) {
            canvas.drawCircle(mapX(pt.phase), mapY(pt.detrendedFlux), 1.8f, dotPaint)
        }

        // Model curve (break polyline on null/non-finite modelFlux)
        var prevX: Float? = null
        var prevY: Float? = null
        for (pt in sorted) {
            val mf = pt.modelFlux?.takeIf { it.isFinite() }
            if (mf == null) {
                prevX = null
                prevY = null
                continue
            }
            val cx = mapX(pt.phase)
            val cy = mapY(mf)
            if (prevX != null && prevY != null) {
                canvas.drawLine(prevX, prevY, cx, cy, modelPaint)
            }
            prevX = cx
            prevY = cy
        }

        // Top header & legend
        canvas.drawText(
            "$fluxUnit vs folded coordinate ($phaseUnit) | N=${sorted.size} | Cyan=data, Red=model",
            left + 6f, top + 11f, textPaint
        )
        // Bottom X-axis ticks
        canvas.drawText(String.format(Locale.US, "%.2f", minP), left + leftPad, top + height - 4f, textPaint)
        canvas.drawText(String.format(Locale.US, "%.2f", (minP + maxP) / 2.0), left + leftPad + plotW * 0.45f, top + height - 4f, textPaint)
        canvas.drawText(String.format(Locale.US, "%.2f", maxP), left + width - rightPad - 24f, top + height - 4f, textPaint)
    }

    private fun csvEscape(raw: String): String {
        return if (raw.contains(",") || raw.contains("\"") || raw.contains("\n") || raw.contains("\r")) {
            "\"${raw.replace("\"", "\"\"")}\""
        } else {
            raw
        }
    }

    internal fun writeCsv(
        outFile: File,
        cleanTic: String,
        detection: XilonDetectionResult,
        vetting: RealVettingAuditReport?,
        fitsBls: RealFitsBlsResult?
    ) {
        require(vettingTic(detection.star.ticId) == cleanTic)
        require(fitsBls == null || vettingTic(fitsBls.ticId) == cleanTic)
        require(vetting == null || (vettingTic(vetting.ticId) == cleanTic &&
            vetting.sourceFitsUri == fitsBls?.dataUri && vetting.usedRawFitsData == (fitsBls != null)))
        outFile.bufferedWriter(Charsets.UTF_8).use { writeCsvRows(it, cleanTic, detection, vetting, fitsBls) }
    }

    private fun writeCsvRows(
        sb: Appendable,
        cleanTic: String,
        detection: XilonDetectionResult,
        vetting: RealVettingAuditReport?,
        fitsBls: RealFitsBlsResult?
    ) {
        // Strictly rectangular 7-column RFC-4180 CSV schema for all record types (SYN-369)
        sb.appendLine("record_type,section_or_source,key_or_sep_arcsec,value_or_gmag,unit_or_deltag,ruwe_or_provenance,flux_ratio_or_flag")

        fun metricRow(section: String, key: String, value: Any?, unit: String, provenance: String) {
            val valStr = metricText(value)
            sb.appendLine(
                listOf("metric", section, key, valStr, unit, provenance, "")
                    .joinToString(",") { csvEscape(it) }
            )
        }

        val fitsMetricsAllowed = fitsBls == null || (fitsBls.hasUsableTransit)
        val transitProv = if (fitsBls != null) "raw_fits_bls" else "catalog_or_mast_dv"
        metricRow("target", "tic_id", cleanTic, "id", "input")
        metricRow("target", "tess_eb_snapshot", if (TessEbSnapshot.contains(cleanTic)) "TARGET_MATCH_REVIEW" else "NO_MATCH_IN_SNAPSHOT", "status", "Villanova 2026-12-18")
        metricRow("target", "canonical_name", detection.archivalCrossMatch.canonicalName, "text", "catalog_reference_only")
        metricRow("target", "archive_status", detection.archivalCrossMatch.status.name, "status", "catalog_reference_only")
        metricRow("target", "archive_period", detection.archivalCrossMatch.literaturePeriodDays, "days", "catalog_reference_only")
        metricRow("target", "ra_deg", detection.star.ra, "deg", "tic_gaia")
        metricRow("target", "dec_deg", detection.star.dec, "deg", "tic_gaia")
        metricRow("target", "tmag", detection.star.tMag, "mag", "tic_gaia")
        metricRow("target", "period_days", (fitsBls?.bestPeriodDays ?: detection.orbitalPeriodDays).takeIf { fitsMetricsAllowed && it.isFinite() && it > 0.0 }, "days", transitProv)
        metricRow("target", "depth_ppm", (fitsBls?.transitDepthPpm ?: detection.transitDepthPpm).takeIf { fitsMetricsAllowed && it.isFinite() && it > 0.0 && it < 1e6 }, "ppm", transitProv)
        metricRow("target", "duration_hours", (fitsBls?.transitDurationHours ?: detection.transitDurationHours).takeIf { fitsMetricsAllowed && it.isFinite() && it > 0.0 }, "hours", transitProv)
        metricRow("target", "sector", fitsBls?.sectorLabel ?: detection.sector, "text", transitProv)
        if (fitsBls == null) metricRow("target", "verdict", detection.verdict.name, "text", "original_detection")
        else metricRow("catalog_reference", "verdict", detection.verdict.name, "text", "catalog_reference_only")
        detection.foldedPhotometry?.provenance?.let { dv ->
            metricRow("mast_dvt", "event", "${dv.tic}/${dv.sectors}/${dv.tce}", "id", dv.tableUrl)
            metricRow("mast_dvt", "folded_coordinate", dv.archivePhaseUnit, "unit", dv.tableUrl)
            metricRow("mast_dvt", "flux_column", dv.fluxColumn, "column", dv.tableUrl)
            metricRow("mast_dvt", "table_rows", dv.tableRowCount, "rows", dv.tableUrl)
            metricRow("mast_dvt", "accepted_residual_rows", dv.acceptedResidualRowCount, "rows", dv.tableUrl)
            metricRow("mast_dvt", "rejected_residual_rows", dv.rejectedResidualRowCount, "rows", dv.tableUrl)
            metricRow("mast_dvt", "chronological_time_vector", "not present in folded archive projection", "text", dv.tableUrl)
            metricRow("mast_dvt", "flux_uncertainty_vector", "not present in folded archive projection", "text", dv.tableUrl)
            metricRow("mast_dvt", "fold_epoch", dv.epochBtjd, dv.timeReference ?: "unknown", dv.tableUrl)
        }
        fitsBls?.let {
            metricRow("fits_bls", "product_sha256", it.fitsSha256, "sha256", it.dataUri)
            metricRow("fits_bls", "cadence_mode", if (it.preserveNativeSampling) "NATIVE" else "LEGACY_GROUPED", "mode", it.dataUri)
            metricRow("fits_bls", "mast_primary_query_fully_paged", it.mastPrimaryRosterComplete, "boolean", "MAST")
            if (it.preserveNativeSampling)
                metricRow("fits_bls", "detrending", "EXACT_CENTERED_24H_MEDIAN", "method", it.dataUri)
        }
        com.synthesis.AppBuildIdentity.current.fields().forEach { (key,value) ->
            metricRow("export_software",key,value,"text","running_exporter_not_historical_analysis")
        }
        metricRow("report","export_scope","INTERNAL_REVIEW_ONLY","status","no_ExoFOP_certification")
        metricRow("vetting", "overall_status", vetting?.overallStatus?.name ?: "NOT_RUN", "status", "local_vetting")
        metricRow("vetting", "overall_note", vetting?.overallDisposition, "text", "local_vetting")
        vetting?.independentFitsStatus?.let {
            metricRow("independent_vetting","fits_identity_status",it,"status","local_validation")
        }
        vetting?.independentEvidence?.let { e ->
            metricRow("independent_vetting","source_sha256",e.fitsSha256,"sha256",e.fitsUri)
            metricRow("independent_vetting","sector",e.sector,"sector",e.fitsUri)
            metricRow("independent_vetting","period",e.periodDays,"days",e.fitsUri)
            metricRow("independent_vetting","epoch",e.epochBtjd,"BTJD",e.fitsUri)
            metricRow("independent_vetting","source_time_reference",e.timeScaleHeader,"text",e.fitsUri)
            metricRow("independent_vetting","cadences",e.analyzedCadences,"count",e.fitsUri)
            metricRow("independent_vetting","native_mode",e.nativeCadenceMode,"boolean",e.fitsUri)
            metricRow("independent_vetting","covered_control_phases",e.coveredControlPhases.joinToString(","),"percent","fixed_ephemeris")
            metricRow("independent_vetting","control_phases_with_dips",e.controlPhasesWithDips.joinToString(","),"percent","fixed_ephemeris")
            metricRow("independent_vetting","pixel_status",e.pixelStatus,"status","scoped_pixel_diagnostics")
            metricRow("independent_vetting","additional_sector_status",e.additionalSectorStatus,"status","independent_sector")
        }

        vetting?.internationalCatalogs?.forEach { evidence ->
            metricRow("international_catalog", evidence.catalog + "_status", evidence.status, "text", evidence.endpoint)
            metricRow("international_catalog", evidence.catalog + "_query", evidence.query, "query", evidence.endpoint)
            metricRow("international_catalog", evidence.catalog + "_checked_at", evidence.checkedAtMillis.toString(), "unix_ms", evidence.endpoint)
            evidence.coverageNote?.let {
                metricRow("international_catalog", evidence.catalog + "_coverage", it, "text", evidence.endpoint)
            }
            evidence.rows.forEachIndexed { index, row ->
                metricRow("international_catalog", evidence.catalog + "_row_" + index, row, "json", evidence.endpoint)
            }
        }
        metricRow("vetting", "individual_fap", "UNAVAILABLE", "status", "uncalibrated")
        metricRow("vetting", "survey_fap", "UNAVAILABLE", "status", "uncalibrated")
        metricRow("vetting", "fap_limitation", "No independently validated null ensemble", "text", "uncalibrated")
        val gaiaSource = vetting?.neighborsWithin60Arcsec?.map { it.gaiaRelease }?.distinct()
            ?.singleOrNull()?.let { "gaia_" + it.lowercase(Locale.ROOT) } ?: "gaia_unspecified"
        metricRow("vetting", "gaia_ruwe", vetting?.targetRuwe, "ratio", gaiaSource)
        metricRow(
            "vetting",
            "contamination_42arcsec_ratio",
            vetting?.aperture42ContaminationRatio?.takeIf { it.isFinite() },
            "flux_ratio",
            "${gaiaSource}_42arcsec"
        )
        metricRow("vetting", "odd_even_status", vetting?.oddEvenStatus?.name, "status", "photometry_vetting")
        metricRow("vetting", "secondary_status", vetting?.secondaryStatus?.name, "status", "photometry_vetting")
        metricRow("vetting", "odd_even_delta_sigma", vetting?.oddEvenSigmaDiff, "sigma", "photometry_vetting")
        metricRow("vetting", "secondary_eclipse_snr", vetting?.secondarySnr, "sigma", "photometry_vetting")
        if (fitsBls != null) {
            if (fitsBls.hasUsableTransit) {
                fun exportControls(section: String, controls: List<com.synthesis.engine.xilon.PhaseControl>) {
                    controls.forEach { c ->
                        val key = "phase_${c.percent}"
                        metricRow(section, key + "_covered", c.covered, "count", "fixed_ephemeris")
                        metricRow(section, key + "_hits", c.hits.takeIf { c.covered > 0 }, "count", "fixed_ephemeris")
                    }
                }
                fitsBls.shape?.let { exportControls("shape", it.controls) }
                val check = fitsBls.sectorCheck
                metricRow("shape","box_r2",fitsBls.shape?.boxR2,"R2","BLS_fixed_depth")
                metricRow("shape","wave_r2",fitsBls.shape?.waveR2,"R2","sinusoid")
                metricRow("shape","harmonic",fitsBls.shape?.harmonic,"index","sinusoid")
                metricRow("shape","primary_control_hits",fitsBls.shape?.takeIf { it.hasControlCoverage }?.controlEvents,"count","max_at_phase_0.25_0.50_0.75")
                metricRow("shape","review",fitsBls.shape?.needsReview?.toString(),"flag","screening")
                val pixel = fitsBls.pixelAudit
                metricRow("pixels","usable_rows",pixel.usableRows.takeIf { pixel.totalRows > 0 },"count","TESS_TPF")
            metricRow("pixels","total_rows",pixel.totalRows.takeIf { it > 0 },"count","TESS_TPF")
            metricRow("pixels","control_events",pixel.controlEvents.takeIf { pixel.totalRows > 0 },"count","TESS_TPF")
            metricRow("pixels","status",pixel.status,"status","TESS_TPF")
                metricRow("pixels","uri",pixel.uri,"uri","TESS_TPF")
                metricRow("pixels","events",pixel.events.takeIf { pixel.totalRows > 0 },"count","TESS_TPF")
                metricRow("pixels","offset",pixel.offset,"pixel","TESS_TPF")
                metricRow("pixels","control_offset",pixel.controlOffset,"pixel","TESS_TPF")
                for (entry in listOf(check) + check.details) {
                    val section = if (entry === check) "sector_check" else "sector_check_${entry.sector}"
                    exportControls(section, entry.controls)
                    metricRow(section, "status", entry.status, "status", "fixed_ephemeris")
                    metricRow(section, "sector", entry.sector, "id", "fixed_ephemeris")
                    metricRow(section, "uri", entry.uri, "uri", "fixed_ephemeris")
                    metricRow(section, "covered", entry.covered, "count", "fixed_ephemeris")
                    metricRow(section, "supported", entry.supported, "count", "fixed_ephemeris")
                    metricRow(section, "control_hits", entry.control.takeIf { entry.hasControlCoverage }, "count", "max_at_phase_0.25_0.50_0.75")
                }
            }
            metricRow("fits_bls","residual_search_requested",fitsBls.residualSearchRequested,"boolean","raw_fits_bls")
            if (fitsMetricsAllowed) for (peak in fitsBls.residualPeaks) {
                val section = "residual_bls_${peak.pass}"
                metricRow(section,"period",peak.periodDays,"days","masked_bls")
                metricRow(section,"epoch",peak.epochBtjd,"BTJD","masked_bls")
                metricRow(section,"duration",peak.durationHours,"hours","masked_bls")
                metricRow(section,"sde",peak.sde,"SDE","masked_bls")
                metricRow(section,"samples",peak.samples,"count","masked_bls")
                metricRow(section,"events",peak.epochs,"count","masked_bls")
                metricRow(section,"alias_review",fitsBls.aliasReview(peak),"text","frequency_drift")
            }
            metricRow("fits_bls", "data_uri", fitsBls.dataUri, "text", "raw_fits_bls")
            metricRow("fits_bls", "flux_column", fitsBls.fluxColumnUsed, "text", "raw_fits_bls")
            metricRow("fits_bls", "source_flux_unit", fitsBls.sourceFluxUnit, "unit", "FITS")
            metricRow("fits_bls", "source_flux_uncertainty_status", fitsBls.sourceFluxUncertaintyStatus, "status", "FITS")
            metricRow("fits_bls", "detrended_flux_unit", "relative_flux_delta", "unit", "raw_fits_bls")
            if (fitsBls.hasUsableTransit) metricRow("fits_bls", "folded_coordinate_unit", "cycles", "unit", "raw_fits_bls")
            metricRow("fits_bls", "time_scale_header", fitsBls.timeScaleHeader, "text", "raw_fits_bls")
            metricRow("fits_bls", "weighting_mode", fitsBls.weightingMode, "text", "raw_fits_bls")
            metricRow("fits_bls", "provenance", fitsBls.provenance, "text", "raw_fits_bls")
            metricRow("fits_bls", "quality", fitsBls.qualityFlagStatus, "status", "raw_fits_bls")
            fitsBls.rejectedProducts.forEachIndexed { index, reason ->
                metricRow("fits_bls", "skipped_product_${index + 1}", reason, "reason", "mast_download")
            }
            metricRow("fits_bls", "below_reference_sde", fitsBls.belowReferenceSde.takeIf { fitsMetricsAllowed }, "flag", "exploratory_SDE_4.0560455766475")
            metricRow("fits_bls", "metrics_allowed", fitsBls.hasUsableTransit, "boolean", "raw_fits_bls")
            metricRow("fits_bls", "status", fitsBls.detectionStatus, "text", "raw_fits_bls")
            metricRow("fits_bls", "supported_epochs", fitsBls.distinctTransitEpochsCount, "count", "raw_fits_bls")
            metricRow("fits_bls", "header_tic_verified", fitsBls.headerTicIdVerified, "boolean", "raw_fits_bls")
            metricRow("fits_bls", "epoch_btjd", fitsBls.bestEpochBtjd.takeIf { fitsMetricsAllowed }, "BTJD", "raw_fits_bls")
            metricRow("fits_bls", "bls_sde", fitsBls.blsSde.takeIf { fitsMetricsAllowed }, "SDE", "raw_fits_bls")
            metricRow("fits_bls","timedel_seconds",fitsBls.nativeCadenceSeconds,"s","FITS_TIMEDEL")
            metricRow("fits_bls","median_bls_spacing_seconds",fitsBls.analyzedMedianSpacingSeconds,"s","ANALYZED_TIMESTAMPS")
            metricRow("fits_bls","bls_samples",fitsBls.validCadences,"count",if (fitsBls.preserveNativeSampling) "native_detrended" else "detrended_binned")
            metricRow("fits_bls","raw_rows",fitsBls.totalRawRows,"count","raw_fits_bls")
            metricRow("fits_bls","accepted_before_binning",fitsBls.acceptedBeforeBinning,"count","raw_fits_bls")
            metricRow("fits_bls","secondary_depth_nonnegative",fitsBls.secondaryDepthPpm,"ppm","phase_0.5")
            metricRow("fits_bls","secondary_error_estimate",fitsBls.secondaryErrorPpm,"ppm","phase_0.5")
            metricRow("fits_bls", "valid_cadences", fitsBls.validCadences, "count", "raw_fits_bls")
        }
        vetting?.neighborsWithin60Arcsec.orEmpty().forEach { n ->
            sb.appendLine(
                listOf(
                    "gaia_neighbor",
                    "${n.gaiaRelease}:${n.sourceId}",
                    n.separationArcsec.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.3f", it) }.orEmpty(),
                    n.gMag.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.3f", it) }.orEmpty(),
                    n.deltaGMag.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.3f", it) }.orEmpty(),
                    n.ruwe?.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.3f", it) } ?: "",
                    "${n.fluxRatio.takeIf { it.isFinite() && it >= 0.0 }?.let { String.format(Locale.US, "%.5f", it) }.orEmpty()}|target=${n.isTargetStar}"
                ).joinToString(",") { csvEscape(it) }
            )
        }
    }
}
