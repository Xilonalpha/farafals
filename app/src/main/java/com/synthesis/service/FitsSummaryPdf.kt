package com.synthesis.service

import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import java.io.OutputStream
import java.util.Locale

internal fun formatFitsSummary(metadata: FitsMetadata): String = buildString {
    fun number(value: Double, units: String = "") = if (value.isFinite())
        String.format(Locale.US, "%.6g", value) + units else "N/A"
    appendLine("OBJECT: ${metadata.targetObject.ifBlank { "N/A" }}")
    appendLine("FITS OBJECT is intended-target metadata; field and measured source identity are unverified.")
    appendLine("DATE-OBS: ${metadata.dateObs.ifBlank { "N/A" }}")
    appendLine("TIMESYS (declared): ${metadata.timeSystem.ifBlank { "N/A" }}")
    appendLine("TREFPOS: ${metadata.timeReferencePosition.ifBlank { "N/A" }} | TIMEREF: ${metadata.legacyTimeReference.ifBlank { "N/A" }}")
    appendLine("MJD-OBS: ${metadata.mjdObsText.ifBlank { "N/A" }} | JD-OBS: ${metadata.jdObsText.ifBlank { "N/A" }}")
    appendLine("JD (raw): ${metadata.jdText.ifBlank { "N/A" }} | BJD_TDB (raw): ${metadata.bjdTdbText.ifBlank { "N/A" }}")
    if (metadata.timeMetadataConflict) appendLine("Timing metadata is conflicting or invalid; no verified epoch.")
    appendLine("NAXIS: ${metadata.width} x ${metadata.height} (BITPIX=${metadata.bitPix})")
    appendLine("EXPTIME: ${number(metadata.expTimeSeconds, " s")} | FILTER: ${metadata.filter.ifBlank { "N/A" }}")
    appendLine("TELESCOP: ${metadata.telescope.ifBlank { "N/A" }}")
    appendLine("BZERO=${number(metadata.bZero)} | BSCALE=${number(metadata.bScale)}")
    append("GAIN=${number(metadata.headerGainElectronsPerAdu ?: Double.NaN, " e-/ADU")} | RDNOISE=${number(metadata.headerReadNoiseElectrons ?: Double.NaN, " e-")}")
}

internal fun writeFitsSummaryPdf(metadata: FitsMetadata, output: OutputStream) {
    require(metadata.width > 0 && metadata.height > 0) { "Antet FITS fără dimensiuni valide" }
    val lines = listOf("SINTESYS - FITS HEADER SUMMARY", "Parsed local FITS metadata. No scientific certification.") +
        listOf("Export software: ${com.synthesis.AppBuildIdentity.current.label()}").flatMap { it.chunked(80) } +
        formatFitsSummary(metadata).lineSequence().flatMap { line -> line.chunked(80).asSequence() }.toList()
    val document = PdfDocument()
    try {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 10f }
        lines.chunked(49).forEachIndexed { index, text ->
            val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, index + 1).create())
            text.forEachIndexed { row, line -> page.canvas.drawText(line, 32f, 35f + row * 15f, paint) }
            document.finishPage(page)
        }
        document.writeTo(output)
    } finally {
        document.close()
    }
}

internal fun RomanEvidenceExport.writePdf(receipt: RomanArchiveReceipt, output: OutputStream) {
    val lines = listOf("SINTESYS - ROMAN MAST", "ARCHIVE RECEIPT - NOT A SCIENCE RESULT") +
        receipt.fields().entries.flatMap { (label, value) -> "$label: ${value ?: "N/A"}".chunked(76) }
    val document = PdfDocument()
    try {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; textSize = 10f; typeface = android.graphics.Typeface.MONOSPACE
        }
        lines.chunked(49).forEachIndexed { index, text ->
            val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, index + 1).create())
            text.forEachIndexed { row, line -> page.canvas.drawText(line, 32f, 35f + row * 15f, paint) }
            document.finishPage(page)
        }
        document.writeTo(output)
    } finally {
        document.close()
    }
}
