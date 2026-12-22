package com.synthesis.service

import com.google.gson.GsonBuilder
import java.io.OutputStream
import java.net.URI
import java.nio.charset.StandardCharsets
import java.time.Instant

/**
 * Receipt for a published MAST metadata record. It is not a product checksum, a
 * calibrated observation, or a signal detection. Unknown fields stay absent.
 */
internal data class RomanArchiveReceipt(
    val observationId: String,
    val productId: String,
    val sourceUrl: String,
    val productLocator: String?,
    val retrievedUtc: Instant,
    val responseSha256: String?,
    val instrument: String,
    val productType: String?,
    val calibrationLevel: String?,
    val observationTime: String?,
    val observationTimeScale: String?,
    val locality: String,
    val program: Int? = null,
    val requestOffset: Int? = null,
    val requestLimit: Int? = null,
    val opticalElement: String? = null,
    val exposureSeconds: Double? = null,
    val datasetCategory: String? = null,
    val access: String? = null,
    val productSha256: String? = null,
    val productBytes: Long? = null,
    val productPurpose: String? = null,
) {
    init {
        val uri = URI(sourceUrl)
        require(uri.scheme == "https" && uri.host == "mast.stsci.edu" &&
            uri.userInfo == null && uri.port == -1 && uri.fragment == null)
        require(observationId.isNotBlank() && productId.isNotBlank())
        require(instrument in setOf("WFI", "CGI") && locality in setOf("LIVE", "CACHE"))
        require((responseSha256 == null) != (productSha256 == null))
        val digest = checkNotNull(responseSha256 ?: productSha256)
        require(digest.matches(Regex("[0-9a-f]{64}")))
        require(if (productSha256 == null) productBytes == null && productPurpose == null else
            productBytes != null && productBytes > 0 && productPurpose in setOf(
                "COMMISSIONING_ASDF_NOT_ANALYZED", "CGI_COMMISSIONING_PSF_REFERENCE_PREVIEW_ONLY"))
        require(observationTime != null || observationTimeScale == null)
        require(program == null || program > 0)
        require(requestOffset == null || requestOffset >= 0)
        require(requestLimit == null || requestLimit > 0)
        require(exposureSeconds == null || exposureSeconds.isFinite() && exposureSeconds >= 0)
        require(listOf(observationId, productId, sourceUrl, productLocator, productType,
            calibrationLevel, observationTime, observationTimeScale, opticalElement, datasetCategory, access).all { it == null ||
            (it.length <= 2048 && it.none(Char::isISOControl)) })
    }

    fun fields(): Map<String, String?> = linkedMapOf(
        "schema" to "sintesys-roman-archive-receipt/1",
        "scope" to if (productSha256 == null) "ARCHIVE_METADATA_ONLY" else "VERIFIED_COMMISSIONING_FILE",
        "observation_id" to observationId,
        "product_id" to productId,
        "source_url" to sourceUrl,
        "product_locator" to productLocator,
        "retrieved_utc" to retrievedUtc.toString(),
        "archive_locality" to locality,
        "metadata_response_sha256" to responseSha256,
        "product_sha256" to productSha256,
        "product_bytes" to productBytes?.toString(),
        "product_purpose" to productPurpose,
        "instrument" to instrument,
        "request_program" to program?.toString(),
        "request_offset" to requestOffset?.toString(),
        "request_limit" to requestLimit?.toString(),
        "optical_element" to opticalElement,
        "exposure_seconds" to exposureSeconds?.toString(),
        "dataset_category" to datasetCategory,
        "access" to access,
        "product_type" to productType,
        "calibration_level" to calibrationLevel,
        "observation_time" to observationTime,
        "observation_time_scale" to observationTimeScale,
        "analysis_algorithm" to null,
        "scientific_status" to "NOT_ANALYZED",
        "decision_reason" to if (productSha256 == null) "METADATA_DOES_NOT_VALIDATE_PHOTOMETRY_OR_A_DETECTION"
            else "COMMISSIONING_FILE_INTEGRITY_ONLY_NO_DETECTION",
        "false_alarm_probability" to null,
    ) + com.synthesis.AppBuildIdentity.current.fields().mapKeys { "exporter_${it.key}" }
}

internal object RomanEvidenceExport {
    private val gson = GsonBuilder().serializeNulls().setPrettyPrinting().create()

    fun writeJson(receipt: RomanArchiveReceipt, output: OutputStream) =
        write(output, gson.toJson(receipt.fields()) + "\n")

    // Protect spreadsheet users without changing the exact values in JSON and PDF.
    private fun csv(s: String): String {
        val v = if (s.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) "'" + s else s
        return "\"" + v.replace("\"", "\"\"") + "\""
    }

    fun writeCsv(receipt: RomanArchiveReceipt, output: OutputStream) {
        val fields = receipt.fields()
        write(output, fields.keys.joinToString(",", transform = ::csv) + "\r\n" +
            fields.values.joinToString(",") { csv(it.orEmpty()) } + "\r\n")
    }

    private fun write(output: OutputStream, value: String) = output.write(value.toByteArray(StandardCharsets.UTF_8))
}
