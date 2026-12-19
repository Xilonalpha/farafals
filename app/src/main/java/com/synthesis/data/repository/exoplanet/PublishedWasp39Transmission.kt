package com.synthesis.data.repository.exoplanet

import java.security.MessageDigest

internal data class PublishedTransmissionBin(
    val wavelengthMicrons: Double,
    val bandwidthMicrons: Double,
    val depthPpm: Double,
    val errorUpperPpm: Double,
    val errorLowerPpm: Double
)

internal object PublishedWasp39Transmission {
    const val asset = "science/wasp39b-alderson-g395h.tbl"
    const val doi = "10.1038/s41586-022-05591-3"
    const val sourceBibcode = "2023Natur.614..664A"
    private const val expectedSha256 = "673864e0da003115352d832c686a6b50abb975f21b6b6368fee61f771ce2a7a8"

    fun readPinned(bytes: ByteArray): List<PublishedTransmissionBin> {
        require(bytes.size in 1..524288)
        val sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
            "%02x".format(it.toInt() and 0xff)
        }
        require(sha256 == expectedSha256) { "Unexpected WASP-39 b source snapshot" }
        return parse(bytes.decodeToString()).also { require(it.size == 344) }
    }

    fun toCsv(rows: List<PublishedTransmissionBin>): String = buildString {
        appendLine("wavelength_um,bandwidth_um,transit_depth_ppm,upper_error_ppm,lower_error_ppm,source_bibcode,doi")
        for (row in rows) appendLine("${row.wavelengthMicrons},${row.bandwidthMicrons},${row.depthPpm},${row.errorUpperPpm},${row.errorLowerPpm},$sourceBibcode,$doi")
    }

    fun parse(input: String): List<PublishedTransmissionBin> {
        val lines = input.lineSequence().filter { it.isNotBlank() }.toList()
        require("\\PL_NAME = WASP-39 b" in lines && "\\SPEC_TYPE = Transmission" in lines &&
            "\\INSTRUMENT = Near Infrared Spectrograph (NIRSpec) - G395H" in lines &&
            "\\REFERENCE = Alderson et al. 2022" in lines)
        val header = lines.indexOfFirst { it.startsWith('|') }
        require(header >= 0 && header + 4 < lines.size)
        fun fields(i: Int) = lines[i].split('|').drop(1).dropLast(1).map { it.trim() }
        require(fields(header).take(6) == listOf("CENTRALWAVELNG", "BANDWIDTH", "PL_TRANDEP", "PL_TRANDEPERR1", "PL_TRANDEPERR2", "PL_TRANDEPLIM"))
        require(fields(header+2).take(6) == listOf("microns", "microns", "%", "", "", ""))
        var previous = 0.0
        return lines.drop(header+4).map { row ->
            val tokens = row.trim().split(Regex("\\s+"), limit = 7)
            require(tokens.size >= 6 && tokens[5] == "0")
            val (w, bw, depth, plus, minus) = tokens.take(5).map(String::toDouble)
            require(w.isFinite() && w > previous && bw.isFinite() && bw > 0.0 &&
                depth.isFinite() && depth > 0 && depth < 100 &&
                plus.isFinite() && plus > 0 && minus.isFinite() && minus < 0)
            previous = w
            PublishedTransmissionBin(w, bw, depth * 10000, plus * 10000, -minus * 10000)
        }
    }
}
