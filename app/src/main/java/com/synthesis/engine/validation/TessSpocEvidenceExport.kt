package com.synthesis.engine.validation

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** A user-owned standalone provenance receipt; never a source of local detection statistics. */
internal class TessSpocEvidenceExport private constructor(
    val suggestedFilename: String,
    private val payload: ByteArray,
) {
    // The chosen SAF provider may fail part way through a write or preserve old trailing bytes.
    // Report success only when reopening the saved document yields the exact UTF-8 bytes.
    fun writeAndVerify(
        openOutput: () -> OutputStream?,
        openInput: () -> InputStream?,
        ensureActive: () -> Unit = {},
    ) {
        ensureActive()
        val out = openOutput() ?: throw IOException("Could not open export destination")
        out.use { it.write(payload) }
        ensureActive()
        val input = openInput() ?: throw IOException("Could not verify exported evidence")
        input.buffered().use {
            for ((index, b) in payload.withIndex()) {
                if (index % 4096 == 0) ensureActive()
                if (it.read() != (b.toInt() and 0xff)) throw IOException("Evidence bytes differ")
            }
            if (it.read() != -1) throw IOException("Unexpected trailing evidence bytes")
        }
        ensureActive()
    }

    companion object {
        private val serializer = GsonBuilder().serializeNulls().setPrettyPrinting().create()

        fun fromVerified(result: TessSpocDvBootstrapImporter.Evidence.Numeric): TessSpocEvidenceExport {
            val k = result.key
            check(TessSpocDvBootstrapImporter.verifiedSourceUrl(k) == result.sourceUrl)
            val json = JsonObject().apply {
                addProperty("schema", "syntesys.tess-spoc-dvr-bootstrap-receipt.v1")
                com.synthesis.AppBuildIdentity.current.fields().forEach { (k,v) -> addProperty("exporter_$k",v) }
                addProperty("source", "NASA TESS SPOC / MAST Data Validation Results XML")
                addProperty("scope", "Official archived TCE only; not a local detection FAP or a planet probability")
                addProperty("product_filename", k.productFilename)
                addProperty("archive_url", result.sourceUrl)
                addProperty("original_xml_sha256", result.xmlSha256)
                addProperty("tic_id", k.ticId.toString())
                addProperty("search_first_sector", k.firstSector)
                addProperty("search_last_sector", k.lastSector)
                addProperty("sectors_observed_mask_index_0_is_sector_0", result.sectorsObservedMask)
                addProperty("tce_number", k.tce)
                addProperty("official_period_days_decimal", result.officialPeriodDaysText)
                addProperty("official_epoch_btjd_tdb_decimal", result.officialEpochBtjdText)
                addProperty("pipeline_task_id", result.pipelineTaskId.toString())
                addProperty("bootstrap_transit_count", result.bootstrapTransitCount)
                // Decimal strings deliberately avoid JSON consumer conversion through binary float.
                addProperty("bootstrap_significance_decimal", result.probabilityText)
            }
            return TessSpocEvidenceExport(
                "${k.productFilename.removeSuffix("_dvr.xml")}_tce${k.tce}_spoc.json",
                (serializer.toJson(json) + "\n").toByteArray(Charsets.UTF_8)
            )
        }
    }
}
