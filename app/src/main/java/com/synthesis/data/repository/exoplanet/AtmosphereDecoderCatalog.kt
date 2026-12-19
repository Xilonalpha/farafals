package com.synthesis.data.repository.exoplanet

import java.security.MessageDigest

internal data class AtmosphereDecoderBin(
    val wavelengthMicrons: Double,
    val halfWidthMicrons: Double,
    val observationPpm: Double,
    val observationErrorPpm: Double,
    val order: Int,
    val referencePpm: Double,
    val withoutWaterPpm: Double,
    val withoutCarbonDioxidePpm: Double
) {
    val residualPpm get() = observationPpm - referencePpm
}

internal object AtmosphereDecoderCatalog {
    const val asset = "science/wasp39b-feinstein-niriss-paired.csv"
    const val doi = "10.1038/s41586-022-05674-1"
    private const val expectedSha256 = "f19c901813ca63e9e2928a5cb0d29e9b5de90f178d75dc6b302ad910f5160991"
    private const val expectedHeader = "wave_um,half_width_um,depth_ppm,depth_error_ppm,order,reference_ppm,no_h2o_ppm,no_co2_ppm"

    fun readPinned(bytes: ByteArray): List<AtmosphereDecoderBin> {
        require(bytes.size in 1..65536)
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
            "%02x".format(it.toInt() and 0xff)
        }
        require(hash == expectedSha256) { "Unexpected NIRISS data version" }
        val lines = bytes.decodeToString().lineSequence().filter { it.isNotBlank() }.toList()
        require(lines.firstOrNull() == expectedHeader)
        val rows = lines.drop(1).map { line ->
            val fields = line.split(',').map(String::toDouble)
            require(fields.size == 8 && fields.all(Double::isFinite))
            require(fields[0] > fields[1] && fields[1] > 0 && fields[3] > 0 &&
                fields[4] in listOf(1.0, 2.0) && listOf(2, 5, 6, 7).all { fields[it] > 0 && fields[it] < 1e6 })
            AtmosphereDecoderBin(fields[0], fields[1], fields[2], fields[3],
                fields[4].toInt(), fields[5], fields[6], fields[7])
        }
        require(rows.size == 327 && rows.count { it.order == 1 } == 263)
        require(rows.groupBy { it.order }.values.all { group ->
            group.zipWithNext().all { (a, b) -> a.wavelengthMicrons < b.wavelengthMicrons }
        })
        return rows
    }
}
