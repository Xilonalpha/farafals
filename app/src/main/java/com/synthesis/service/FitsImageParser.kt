package com.synthesis.service

import java.io.DataInputStream
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

typealias FitsHeader = FitsMetadata

data class FitsMetadata(
    val isSimple: Boolean = true,
    val bitPix: Int = 16,
    val nAxis: Int = 2,
    val width: Int = 0,
    val height: Int = 0,
    val bZero: Double = 0.0,
    val bScale: Double = 1.0,
    val gainElectronsPerAdu: Double = Double.NaN,
    val readNoiseElectrons: Double = Double.NaN,
    val dateObs: String = "",
    val expTimeSeconds: Double = Double.NaN,
    val targetObject: String = "",
    val telescope: String = "",
    val filter: String = "",
    val dataOffsetBytes: Int = 2880,
    val blankValue: Long? = null,
    val headerGainElectronsPerAdu: Double? = null,
    val headerReadNoiseElectrons: Double? = null,
    val brightnessUnit: String = "",
    val timeSystem: String = "",
    // Raw FITS timing cards: precision and semantics must not be discarded.
    val timeReferencePosition: String = "",
    val legacyTimeReference: String = "",
    val mjdObsText: String = "",
    val jdObsText: String = "",
    val jdText: String = "",
    val bjdTdbText: String = "",
    val timeMetadataConflict: Boolean = false
)

data class FitsImageData(
    val metadata: FitsMetadata,
    val pixels: FloatArray,
    val doublePixels: DoubleArray? = null,
    val isPreviewFiltered: Boolean = false,
    val validPixelMask: BooleanArray? = null
) {
    fun getPixel(x: Int, y: Int): Float {
        if (x < 0 || x >= metadata.width || y < 0 || y >= metadata.height) return Float.NaN
        return pixels[y * metadata.width + x]
    }

    fun getPixelDouble(x: Int, y: Int): Double {
        if (x < 0 || x >= metadata.width || y < 0 || y >= metadata.height) return Double.NaN
        val idx = y * metadata.width + x
        if (validPixelMask != null && !validPixelMask[idx]) return Double.NaN
        return doublePixels?.get(idx) ?: pixels[idx].toDouble()
    }
}

data class AperturePhotometryResult(
    val targetX: Float,
    val targetY: Float,
    val apertureRadiusPix: Float,
    val totalApertureFlux: Double,
    val skyBackgroundPerPix: Double,
    val netSourceFlux: Double,
    val instrumentalMagnitude: Double,
    val signalToNoiseRatio: Double,
    val aperturePixelCount: Int,
    val skySampleCount: Int = 0,
    val isNonDetection: Boolean = false,
    val isEdgeClipped: Boolean = false,
    val isSnrCalibrated: Boolean = false,
    val zeroPointConvention: Double = 25.0,
    val qualityWarning: String? = null
)

/**
 * Pure-Kotlin binary FITS (Flexible Image Transport System) parser conforming to
 * NASA/IAU FITS Standard 4.0 (2880-byte header blocks, mandatory SIMPLE/BITPIX/NAXIS/END,
 * big-endian 8/16/32/64/-32/-64 arrays, default BZERO = 0.0, BSCALE = 1.0, BLANK masking)
 * and standard CCD aperture photometry.
 */
@Singleton
class FitsImageParser @Inject constructor() {

    companion object {
        private val VALID_BITPIX = setOf(8, 16, 32, 64, -32, -64)
        private const val MAX_EXACT_DOUBLE_INT: Long = 1L shl 53 // 9,007,199,254,740,992
        private const val MAX_IMAGE_PIXELS: Long = 100_000_000L
        private const val MIN_SKY_SAMPLES = 8
    }

    fun parseFitsHeader(bytes: ByteArray): FitsMetadata =
        DataInputStream(bytes.inputStream()).use { parseHeader(it,bytes.size.toLong()) }

    fun parseFitsHeader(file: File): FitsMetadata =
        DataInputStream(file.inputStream().buffered()).use { parseHeader(it,file.length()) }

    private fun parseHeader(input: DataInputStream, length: Long): FitsMetadata {
        if (length < 2880) {
            throw IllegalArgumentException("Invalid FITS: byte array is smaller than minimum 2880-byte header block.")
        }

        var hasSimple = false
        var simpleIsTrue = false
        var hasBitPix = false
        var bitPix = 0
        var hasNAxis = false
        var nAxis = -1
        var width = 0
        var height = 0
        // FITS Standard 4.0 Section 4.4.2.5: default BZERO = 0.0, BSCALE = 1.0
        var bZero = 0.0
        var bScale = 1.0
        var blankValue: Long? = null
        // SYN-079: Keep header GAIN/RDNOISE nullable so uncalibrated defaults are never mistaken for measurements
        var headerGain: Double? = null
        var headerReadNoise: Double? = null
        var brightnessUnit = ""
        var dateObs = ""
        var timeSystem = ""
        var timeReferencePosition = ""
        var legacyTimeReference = ""
        var mjdObsText = ""
        var jdObsText = ""
        var jdText = ""
        var bjdTdbText = ""
        var timeMetadataConflict = false
        val timingCardValues = mutableMapOf<String,String>()
        fun rememberTiming(key: String, raw: String?): String {
            if (raw.isNullOrBlank()) {
                timeMetadataConflict = true
                return timingCardValues[key].orEmpty()
            }
            val previous = timingCardValues.putIfAbsent(key, raw)
            if (previous != null && previous != raw) timeMetadataConflict = true
            return previous ?: raw
        }
        var expTime = Double.NaN
        var objName = ""
        var telescope = ""
        var filter = ""

        var headerOffset = 0
        var reachedEnd = false

        val rawCard = ByteArray(80)
        while (headerOffset.toLong() + 80 <= length && !reachedEnd) {
            require(headerOffset <= Int.MAX_VALUE - 2880) { "FITS header offset out of range." }
            input.readFully(rawCard)
            val card = String(rawCard, Charsets.US_ASCII)
            val key = card.take(8).trim()

            when (key) {
                "SIMPLE" -> {
                    hasSimple = true
                    simpleIsTrue = extractBooleanVal(card) == true
                }
                "BITPIX" -> {
                    val parsed = extractIntVal(card)
                    if (parsed != null) {
                        hasBitPix = true
                        bitPix = parsed
                    }
                }
                "NAXIS" -> {
                    val parsed = extractIntVal(card)
                    if (parsed != null) {
                        hasNAxis = true
                        nAxis = parsed
                    }
                }
                "NAXIS1" -> width = extractIntVal(card) ?: width
                "NAXIS2" -> height = extractIntVal(card) ?: height
                "BZERO" -> {
                    val v = extractDoubleVal(card)
                    if (v == null || !v.isFinite()) throw IllegalArgumentException("Invalid FITS BZERO value.")
                    bZero = v
                }
                "BSCALE" -> {
                    val v = extractDoubleVal(card)
                    if (v == null || !v.isFinite() || v == 0.0) throw IllegalArgumentException("Invalid FITS BSCALE value ($v).")
                    bScale = v
                }
                "BLANK" -> {
                    val v = extractLongVal(card)
                    blankValue = v ?: throw IllegalArgumentException("Invalid FITS BLANK value.")
                }
                // SYN-080: Reject invalid GAIN (<=0 or NaN) or RDNOISE (<0 or NaN) instead of silently clamping
                "GAIN", "EGAIN" -> {
                    val v = extractDoubleVal(card)
                    if (v == null || !v.isFinite() || v <= 0.0) {
                        throw IllegalArgumentException("Invalid FITS calibration keyword $key: $v (must be finite and > 0).")
                    }
                    headerGain = v
                }
                "RDNOISE", "READNOIS" -> {
                    val v = extractDoubleVal(card)
                    if (v == null || !v.isFinite() || v < 0.0) {
                        throw IllegalArgumentException("Invalid FITS calibration keyword $key: $v (must be finite and >= 0).")
                    }
                    headerReadNoise = v
                }
                "BUNIT" -> brightnessUnit = extractStringVal(card) ?: ""
                "DATE-OBS" -> dateObs = rememberTiming(key, extractStringVal(card))
                "TIMESYS" -> timeSystem = rememberTiming(key, extractStringVal(card))
                "TREFPOS" -> timeReferencePosition = rememberTiming(key, extractStringVal(card))
                "TIMEREF" -> legacyTimeReference = rememberTiming(key, extractStringVal(card))
                "MJD-OBS" -> mjdObsText = rememberTiming(key,card.substringAfter('=', "").substringBefore('/').trim())
                "JD-OBS" -> jdObsText = rememberTiming(key,card.substringAfter('=', "").substringBefore('/').trim())
                "JD" -> jdText = card.substringAfter('=').substringBefore('/').trim()
                "BJD_TDB" -> bjdTdbText = card.substringAfter('=').substringBefore('/').trim()
                "EXPTIME", "EXPOSURE" -> {
                    val value = extractDoubleVal(card)?.takeIf { it.isFinite() && it >= 0.0 }
                    if (value == null || (expTime.isFinite() && expTime != value)) timeMetadataConflict = true
                    if (!expTime.isFinite() && value != null) expTime = value
                }
                "OBJECT" -> objName = extractStringVal(card) ?: objName
                "TELESCOP" -> telescope = extractStringVal(card) ?: telescope
                "FILTER" -> filter = extractStringVal(card) ?: filter
                "END" -> reachedEnd = true
            }

            headerOffset += 80
        }

        if (!reachedEnd) {
            throw IllegalArgumentException("Invalid FITS header: missing mandatory END card.")
        }
        if (!hasSimple || !simpleIsTrue) {
            throw IllegalArgumentException("Invalid FITS header: missing or false mandatory SIMPLE = T card.")
        }
        if (!hasBitPix || bitPix !in VALID_BITPIX) {
            throw IllegalArgumentException("Invalid FITS header: missing or unsupported BITPIX ($bitPix).")
        }
        if (!hasNAxis || nAxis !in 0..999) {
            throw IllegalArgumentException("Invalid FITS header: missing or negative NAXIS ($nAxis).")
        }

        // Align data offset to next 2880-byte block boundary
        val remainder = headerOffset % 2880
        val dataOffset = if (remainder == 0) headerOffset else headerOffset + (2880 - remainder)
        require(dataOffset <= length) { "Truncated FITS header padding." }
        require(input.skipBytes(dataOffset-headerOffset)==dataOffset-headerOffset) { "Truncated FITS header padding." }
        require(blankValue == null || bitPix > 0) { "BLANK is only valid for integer FITS images." }

        return FitsMetadata(
            isSimple = simpleIsTrue,
            bitPix = bitPix,
            nAxis = nAxis,
            width = width,
            height = height,
            bZero = bZero,
            bScale = bScale,
            gainElectronsPerAdu = headerGain ?: Double.NaN,
            readNoiseElectrons = headerReadNoise ?: Double.NaN,
            dateObs = dateObs,
            expTimeSeconds = expTime,
            targetObject = objName,
            telescope = telescope,
            filter = filter,
            dataOffsetBytes = dataOffset,
            blankValue = blankValue,
            headerGainElectronsPerAdu = headerGain,
            headerReadNoiseElectrons = headerReadNoise,
            brightnessUnit = brightnessUnit,
            timeSystem = timeSystem,
            timeReferencePosition = timeReferencePosition,
            legacyTimeReference = legacyTimeReference,
            mjdObsText = mjdObsText,
            jdObsText = jdObsText,
            jdText = jdText,
            bjdTdbText = bjdTdbText,
            timeMetadataConflict = timeMetadataConflict
        )
    }

    /**
     * Parses raw 2D FITS image data.
     * Note: `applySnrFilter` defaults to `false` to preserve linear photometric counts
     * for accurate aperture photometry; preview-filtered images are flagged with `isPreviewFiltered = true`
     * and rejected by `computeAperturePhotometry`.
     */
    fun parseFitsImage(
        bytes: ByteArray,
        applySnrFilter: Boolean = false,
        snrThreshold: Float = 3.0f
    ): FitsImageData = DataInputStream(bytes.inputStream()).use {
        decode(it,bytes.size.toLong(),applySnrFilter,snrThreshold)
    }

    fun parseFitsImage(file: File, applySnrFilter: Boolean = false, snrThreshold: Float = 3.0f): FitsImageData =
        DataInputStream(file.inputStream().buffered(64 * 1024)).use {
            decode(it,file.length(),applySnrFilter,snrThreshold)
        }

    private fun decode(input: DataInputStream, length: Long, applySnrFilter: Boolean, snrThreshold: Float): FitsImageData {
        val meta = parseHeader(input,length)
        if (meta.nAxis != 2) {
            throw IllegalArgumentException("Unsupported FITS image dimensionality: expected NAXIS=2, got NAXIS=${meta.nAxis}.")
        }
        if (meta.width <= 0 || meta.height <= 0) {
            throw IllegalArgumentException("Invalid FITS dimensions: ${meta.width}x${meta.height}")
        }

        val numPixelsLong = meta.width.toLong() * meta.height.toLong()
        if (numPixelsLong <= 0L || numPixelsLong > MAX_IMAGE_PIXELS) {
            throw IllegalArgumentException("FITS image dimensions out of supported range: ${meta.width}x${meta.height} ($numPixelsLong pixels).")
        }
        val numPixels = numPixelsLong.toInt()

        val bytesPerPixel = when (meta.bitPix) {
            8 -> 1L
            16 -> 2L
            32, -32 -> 4L
            64, -64 -> 8L
            else -> throw IllegalArgumentException("Unsupported or invalid BITPIX: ${meta.bitPix}")
        }

        val expectedDataBytes = numPixelsLong * bytesPerPixel
        val availableBytes = length - meta.dataOffsetBytes.toLong()
        if (availableBytes < expectedDataBytes) {
            throw IllegalArgumentException(
                "Truncated FITS image data: expected $expectedDataBytes bytes for ${meta.width}x${meta.height} (BITPIX=${meta.bitPix}), but only ${availableBytes.coerceAtLeast(0L)} bytes available."
            )
        }
        if (expectedDataBytes > Int.MAX_VALUE.toLong()) {
            throw IllegalArgumentException("FITS image payload exceeds addressable buffer size: $expectedDataBytes bytes.")
        }

        val pixels = FloatArray(numPixels)
        // SYN-082: Preserve full Double precision for BITPIX = 32, 64, -64 (BITPIX=32 exceeds 24-bit Float precision at 16777217)
        val doublePixels = if (meta.bitPix == 32 || meta.bitPix == 64 || meta.bitPix == -64 || meta.bScale != 1.0 || meta.bZero != 0.0) DoubleArray(numPixels) else null
        val validMask = BooleanArray(numPixels) { true }
        val blank = meta.blankValue

        // SYN-081: Check integer BLANK before BZERO/BSCALE scaling, and mask NaN/Inf in floating-point images
        when (meta.bitPix) {
            8 -> {
                for (i in 0 until numPixels) {
                    val rawInt = input.readUnsignedByte()
                    if (blank != null && rawInt.toLong() == blank) {
                        validMask[i] = false
                        pixels[i] = Float.NaN
                    } else {
                        val physical = meta.bZero + meta.bScale * rawInt.toDouble()
                        doublePixels?.set(i, physical)
                        pixels[i] = physical.toFloat()
                    }
                }
            }
            16 -> {
                for (i in 0 until numPixels) {
                    val rawShort = input.readShort()
                    if (blank != null && rawShort.toLong() == blank) {
                        validMask[i] = false
                        pixels[i] = Float.NaN
                    } else {
                        val physical = meta.bZero + meta.bScale * rawShort.toDouble()
                        doublePixels?.set(i, physical)
                        pixels[i] = physical.toFloat()
                    }
                }
            }
            32 -> {
                for (i in 0 until numPixels) {
                    val rawInt = input.readInt()
                    if (blank != null && rawInt.toLong() == blank) {
                        validMask[i] = false
                        doublePixels!![i] = Double.NaN
                        pixels[i] = Float.NaN
                    } else {
                        val physical = meta.bZero + meta.bScale * rawInt.toDouble()
                        doublePixels!![i] = physical
                        pixels[i] = physical.toFloat()
                    }
                }
            }
            64 -> {
                for (i in 0 until numPixels) {
                    val rawLong = input.readLong()
                    if (blank != null && rawLong == blank) {
                        validMask[i] = false
                        doublePixels!![i] = Double.NaN
                        pixels[i] = Float.NaN
                    } else {
                        if (rawLong < -MAX_EXACT_DOUBLE_INT || rawLong > MAX_EXACT_DOUBLE_INT) {
                            throw IllegalArgumentException(
                                "BITPIX=64 pixel value ($rawLong) exceeds exact IEEE-754 Double integer precision (2^53); lossy conversion refused."
                            )
                        }
                        val physical = meta.bZero + meta.bScale * rawLong.toDouble()
                        doublePixels!![i] = physical
                        pixels[i] = physical.toFloat()
                    }
                }
            }
            -32 -> {
                for (i in 0 until numPixels) {
                    val raw = input.readFloat().toDouble()
                    if (!raw.isFinite()) {
                        validMask[i] = false
                        pixels[i] = Float.NaN
                    } else {
                        val physical = meta.bZero + meta.bScale * raw
                        doublePixels?.set(i, physical)
                        pixels[i] = physical.toFloat()
                    }
                }
            }
            -64 -> {
                for (i in 0 until numPixels) {
                    val raw = input.readDouble()
                    if (!raw.isFinite()) {
                        validMask[i] = false
                        doublePixels!![i] = Double.NaN
                        pixels[i] = Float.NaN
                    } else {
                        val physical = meta.bZero + meta.bScale * raw
                        doublePixels!![i] = physical
                        pixels[i] = physical.toFloat()
                    }
                }
            }
            else -> {
                throw IllegalArgumentException("Unsupported BITPIX: ${meta.bitPix}")
            }
        }

        for (i in 0 until numPixels) {
            if (!validMask[i] || !(doublePixels?.get(i) ?: pixels[i].toDouble()).isFinite()) {
                validMask[i] = false
                doublePixels?.set(i, Double.NaN)
                pixels[i] = Float.NaN
            } else if (!pixels[i].isFinite()) {
                pixels[i] = Float.NaN // preview cannot represent this finite Double
            }
        }
        val processedPixels = if (applySnrFilter) {
            applySnrFilterToBuffer(
                pixels = pixels,
                width = meta.width,
                height = meta.height,
                snrThreshold = snrThreshold
            )
        } else {
            pixels
        }

        return FitsImageData(
            metadata = meta,
            pixels = processedPixels,
            doublePixels = if (applySnrFilter) null else doublePixels,
            isPreviewFiltered = applySnrFilter,
            validPixelMask = validMask
        )
    }

    /**
     * Optional visual display denoising & cosmic-ray clipping filter.
     * SYN-083: Marks output with `isPreviewFiltered = true` and forbids quantitative aperture photometry on it.
     */
    fun applyAtmosphericSnrFilter(
        imageData: FitsImageData,
        snrThreshold: Float = 3.0f,
        gridSize: Int = 32,
        clipCosmicRays: Boolean = true
    ): FitsImageData {
        val filtered = applySnrFilterToBuffer(
            pixels = imageData.pixels,
            width = imageData.metadata.width,
            height = imageData.metadata.height,
            snrThreshold = snrThreshold,
            gridSize = gridSize,
            clipCosmicRays = clipCosmicRays
        )
        return FitsImageData(
            metadata = imageData.metadata,
            pixels = filtered,
            doublePixels = null,
            isPreviewFiltered = true,
            validPixelMask = imageData.validPixelMask
        )
    }

    fun applySnrFilterToBuffer(
        pixels: FloatArray,
        width: Int,
        height: Int,
        snrThreshold: Float = 3.0f,
        gridSize: Int = 32,
        clipCosmicRays: Boolean = true
    ): FloatArray {
        val n = width * height
        if (n <= 0 || pixels.size < n) return pixels

        val filtered = FloatArray(n)

        val gridCols = (width / gridSize).coerceAtLeast(1)
        val gridRows = (height / gridSize).coerceAtLeast(1)
        val bgGrid = FloatArray(gridCols * gridRows)
        val sigmaGrid = FloatArray(gridCols * gridRows)

        for (gy in 0 until gridRows) {
            val yStart = gy * height / gridRows
            val yEnd = (gy + 1) * height / gridRows
            for (gx in 0 until gridCols) {
                val xStart = gx * width / gridCols
                val xEnd = (gx + 1) * width / gridCols

                val cellPixels = mutableListOf<Float>()
                for (y in yStart until yEnd step 2) {
                    val rowOffset = y * width
                    for (x in xStart until xEnd step 2) {
                        val v = pixels[rowOffset + x]
                        if (v.isFinite()) cellPixels.add(v)
                    }
                }
                cellPixels.sort()
                val cellCount = cellPixels.size
                if (cellCount > 0) {
                    val med = cellPixels[cellCount / 2]
                    val q25 = cellPixels[cellCount / 4]
                    val q75 = cellPixels[(cellCount * 3) / 4]
                    val sigma = ((q75 - q25) / 1.349f).coerceAtLeast(1.0f)
                    val gIdx = gy * gridCols + gx
                    bgGrid[gIdx] = med
                    sigmaGrid[gIdx] = sigma
                }
            }
        }

        for (y in 0 until height) {
            val gy = (y * gridRows / height).coerceIn(0, gridRows - 1)
            val rowOffset = y * width
            for (x in 0 until width) {
                val gx = (x * gridCols / width).coerceIn(0, gridCols - 1)
                val gIdx = gy * gridCols + gx
                val bg = bgGrid[gIdx]
                val sigma = sigmaGrid[gIdx]

                val rawVal = pixels[rowOffset + x]
                if (!rawVal.isFinite()) {
                    filtered[rowOffset + x] = Float.NaN
                    continue
                }
                val netSignal = rawVal - bg
                val pixelSnr = netSignal / sigma

                if (clipCosmicRays && pixelSnr > 50.0f) {
                    var neighborSum = 0f
                    var neighborCount = 0
                    for (dy in -1..1) {
                        for (dx in -1..1) {
                            if (dx == 0 && dy == 0) continue
                            val nx = x + dx
                            val ny = y + dy
                            if (nx in 0 until width && ny in 0 until height) {
                                val nv = pixels[ny * width + nx]
                                if (nv.isFinite()) {
                                    neighborSum += nv
                                    neighborCount++
                                }
                            }
                        }
                    }
                    val avgNeighbor = if (neighborCount > 0) neighborSum / neighborCount else bg
                    if (rawVal > avgNeighbor * 3.5f) {
                        filtered[rowOffset + x] = avgNeighbor
                        continue
                    }
                }

                if (pixelSnr < snrThreshold) {
                    val attenuation = (pixelSnr / snrThreshold).coerceAtLeast(0f).let { it * it }
                    filtered[rowOffset + x] = bg + (netSignal * attenuation)
                } else {
                    filtered[rowOffset + x] = rawVal
                }
            }
        }

        return filtered
    }

    /**
     * Standard CCD synthetic aperture photometry with median sky annulus subtraction
     * and the standard CCD SNR equation (Howell 2006) incorporating GAIN and RDNOISE.
     *
     * SYN-083: Refuses preview-filtered images.
     * SYN-084: Validates aperture geometry and detects edge clipping.
     * SYN-085: Requires >= MIN_SKY_SAMPLES valid background pixels (never defaults missing sky to 0).
     * SYN-086: Uses Double.NaN + isNonDetection=true instead of sentinel 99.0 magnitude, and labels ZP=25.0 instrumental convention.
     * SYN-087: Propagates median background uncertainty (pi/2 * sigma_sky^2 / n_sky) and requires calibrated gain/read-noise for calibrated SNR.
     */
    fun computeAperturePhotometry(
        imageData: FitsImageData,
        targetX: Float,
        targetY: Float,
        apRadius: Float = 5.0f,
        skyInRadius: Float = 10.0f,
        skyOutRadius: Float = 15.0f,
        linearityLimit: Double? = null
    ): AperturePhotometryResult {
        require(!imageData.isPreviewFiltered) {
            "Quantitative aperture photometry is forbidden on preview-filtered FITS images; re-parse with applySnrFilter = false."
        }
        require(targetX.isFinite() && targetY.isFinite()) { "Target coordinates must be finite." }
        require(apRadius.isFinite() && apRadius > 0f && skyInRadius.isFinite() && skyOutRadius.isFinite() && skyInRadius > apRadius && skyOutRadius > skyInRadius) {
            "Invalid aperture/annulus geometry: ap=$apRadius, skyIn=$skyInRadius, skyOut=$skyOutRadius"
        }
        require(
            targetX >= 0f && targetX < imageData.metadata.width.toFloat() &&
                targetY >= 0f && targetY < imageData.metadata.height.toFloat()
        ) {
            "Target ($targetX, $targetY) lies outside image bounds (${imageData.metadata.width}x${imageData.metadata.height})."
        }

        val isEdgeClipped = (targetX - apRadius < 0f) || (targetX + apRadius > (imageData.metadata.width - 1).toFloat()) ||
            (targetY - apRadius < 0f) || (targetY + apRadius > (imageData.metadata.height - 1).toFloat())

        var apFluxSum = 0.0
        var apPixelCount = 0
        var apMaskedCount = 0
        var apPeak = Double.NEGATIVE_INFINITY

        val skyPixelValues = mutableListOf<Double>()

        val xMin = (targetX - skyOutRadius).toInt().coerceAtLeast(0)
        val xMax = (targetX + skyOutRadius).toInt().coerceAtMost(imageData.metadata.width - 1)
        val yMin = (targetY - skyOutRadius).toInt().coerceAtLeast(0)
        val yMax = (targetY + skyOutRadius).toInt().coerceAtMost(imageData.metadata.height - 1)

        val apR2 = apRadius * apRadius
        val skyInR2 = skyInRadius * skyInRadius
        val skyOutR2 = skyOutRadius * skyOutRadius

        for (y in yMin..yMax) {
            for (x in xMin..xMax) {
                val dx = x - targetX
                val dy = y - targetY
                val dist2 = dx * dx + dy * dy

                val pixVal = imageData.getPixelDouble(x, y)

                if (dist2 <= apR2) {
                    if (pixVal.isFinite()) {
                        apPeak = maxOf(apPeak, pixVal)
                        apFluxSum += pixVal
                        apPixelCount++
                    } else {
                        apMaskedCount++
                    }
                } else if (dist2 in skyInR2..skyOutR2) {
                    if (pixVal.isFinite()) {
                        skyPixelValues.add(pixVal)
                    }
                }
            }
        }

        val warnings = mutableListOf<String>()
        require(linearityLimit == null || (linearityLimit.isFinite() && linearityLimit > 0.0))
        val exceedsLinearity = linearityLimit != null && apPeak >= linearityLimit
        if (linearityLimit == null) warnings.add("Detector linearity limit unknown")
        if (exceedsLinearity) warnings.add("Aperture exceeds detector linearity limit")
        if (isEdgeClipped) warnings.add("Aperture clipped at image boundary")
        if (apMaskedCount > 0) warnings.add("$apMaskedCount BLANK/NaN pixel(s) excluded from aperture")

        skyPixelValues.sort()
        val nSky = skyPixelValues.size
        // SYN-085: Insufficient sky annulus pixels -> background unavailable (NEVER default to 0.0)
        if (nSky < MIN_SKY_SAMPLES || apPixelCount == 0 || isEdgeClipped || apMaskedCount > 0 || exceedsLinearity) {
            warnings.add("Quantitative photometry unavailable: insufficient sky samples, empty, clipped or masked aperture")
            return AperturePhotometryResult(
                targetX = targetX,
                targetY = targetY,
                apertureRadiusPix = apRadius,
                totalApertureFlux = apFluxSum,
                skyBackgroundPerPix = Double.NaN,
                netSourceFlux = Double.NaN,
                instrumentalMagnitude = Double.NaN,
                signalToNoiseRatio = Double.NaN,
                aperturePixelCount = apPixelCount,
                skySampleCount = nSky,
                isNonDetection = true,
                isEdgeClipped = isEdgeClipped,
                isSnrCalibrated = false,
                qualityWarning = warnings.joinToString("; ")
            )
        }

        val skyBkgMedian = skyPixelValues[nSky / 2] / 2.0 + skyPixelValues[(nSky - 1) / 2] / 2.0

        // Empirical sky scatter via MAD (1.4826 * MAD)
        val absDevs = skyPixelValues.map { abs(it - skyBkgMedian) }.sorted()
        val skySigmaAdu = 1.4826 * (absDevs[absDevs.size / 2] / 2.0 + absDevs[(absDevs.size - 1) / 2] / 2.0)

        val netFluxAdu = apFluxSum - (apPixelCount * skyBkgMedian)
        val isNonDetection = !netFluxAdu.isFinite() || netFluxAdu <= 0.0
        // SYN-086: Instrumental magnitude with explicit ZP=25.0 convention; NaN + isNonDetection=true for non-detections (no sentinel 99.0)
        val instrumentalMag = if (!isNonDetection) {
            -2.5 * log10(netFluxAdu) + 25.0
        } else {
            Double.NaN
        }

        // SYN-079, SYN-087: Propagate median sky uncertainty (var(median) = (pi/2) * sigma_sky^2 / n_sky).
        // Only mark SNR calibrated when GAIN (and RDNOISE if available) came from FITS header!
        val headerGain = imageData.metadata.headerGainElectronsPerAdu
        val headerRdNoise = imageData.metadata.headerReadNoiseElectrons
        val isAdu = imageData.metadata.brightnessUnit.trim().equals("ADU", ignoreCase = true)
        val isSnrCalibrated = isAdu && headerGain != null && headerGain.isFinite() && headerGain > 0.0 && headerRdNoise != null && headerRdNoise.isFinite() && headerRdNoise >= 0.0
        if (!isSnrCalibrated) {
            warnings.add("BUNIT=ADU and valid GAIN/RDNOISE not established; empirical background-only SNR (uncalibrated)")
        }

        val medianSkyFactor = 1.0 + (Math.PI / 2.0) * (apPixelCount.toDouble() / nSky.toDouble())
        val snr = if (!isNonDetection && apPixelCount > 0) {
            if (isSnrCalibrated) {
                val gain = headerGain!!
                val readNoise = headerRdNoise!!
                val sourceElectrons = gain * netFluxAdu
                val skyVarPerPixElectrons = max(
                    gain * skyBkgMedian.coerceAtLeast(0.0) + readNoise * readNoise,
                    (gain * skySigmaAdu) * (gain * skySigmaAdu)
                )
                val totalVariance = sourceElectrons + apPixelCount * medianSkyFactor * skyVarPerPixElectrons
                if (totalVariance.isFinite() && totalVariance > 0.0) sourceElectrons / sqrt(totalVariance) else Double.NaN
            } else {
                // Empirical ADU-only SNR when header calibration is unavailable (no invented gain=1/rdnoise=0 claim)
                val skyVarAdu = skySigmaAdu * skySigmaAdu
                val totalVarAdu = apPixelCount * medianSkyFactor * skyVarAdu
                if (totalVarAdu.isFinite() && totalVarAdu > 0.0) netFluxAdu / sqrt(totalVarAdu) else Double.NaN
            }
        } else {
            Double.NaN
        }

        return AperturePhotometryResult(
            targetX = targetX,
            targetY = targetY,
            apertureRadiusPix = apRadius,
            totalApertureFlux = apFluxSum,
            skyBackgroundPerPix = skyBkgMedian,
            netSourceFlux = netFluxAdu,
            instrumentalMagnitude = instrumentalMag,
            signalToNoiseRatio = snr.takeIf { it.isFinite() } ?: Double.NaN,
            aperturePixelCount = apPixelCount,
            skySampleCount = nSky,
            isNonDetection = isNonDetection,
            isEdgeClipped = isEdgeClipped,
            isSnrCalibrated = isSnrCalibrated,
            qualityWarning = warnings.takeIf { it.isNotEmpty() }?.joinToString("; ")
        )
    }

    private fun extractLongVal(card: String): Long? {
        val eqIdx = card.indexOf('=')
        if (eqIdx == -1) return null
        val sub = card.substring(eqIdx + 1).split("/")[0].trim()
        return sub.toLongOrNull()
    }

    private fun extractBooleanVal(card: String): Boolean? {
        val eqIdx = card.indexOf('=')
        if (eqIdx == -1) return null
        val sub = card.substring(eqIdx + 1).split("/")[0].trim()
        return when (sub) {
            "T" -> true
            "F" -> false
            else -> null
        }
    }

    private fun extractIntVal(card: String): Int? {
        val eqIdx = card.indexOf('=')
        if (eqIdx == -1) return null
        val sub = card.substring(eqIdx + 1).split("/")[0].trim()
        return sub.toIntOrNull()
    }

    private fun extractDoubleVal(card: String): Double? {
        val eqIdx = card.indexOf('=')
        if (eqIdx == -1) return null
        val sub = card.substring(eqIdx + 1).split("/")[0].trim()
        return sub.replace('D', 'E').replace('d', 'e').toDoubleOrNull()
    }

    private fun extractStringVal(card: String): String? {
        val firstQuote = card.indexOf('\'')
        if (firstQuote == -1) return null
        val secondQuote = card.indexOf('\'', firstQuote + 1)
        if (secondQuote == -1) return null
        return card.substring(firstQuote + 1, secondQuote).trim()
    }
}

/** Private spool owned by caller; returns size, 0 (empty), -1 (oversize), or -2 (not FITS). */
internal fun stageLocalFits(input: java.io.InputStream, destination: File, maxBytes: Int,
    checkActive: () -> Unit = {}
): Long {
    require(maxBytes > 0)
    val chunk = ByteArray(16 * 1024)
    var length = 0L
    destination.outputStream().buffered().use { out ->
        while (true) {
            checkActive()
            var n = input.read(chunk,0,minOf(chunk.size.toLong(),maxBytes-length+1).toInt())
            if (n < 0) break
            if (n == 0) {
                val value = input.read()
                if (value < 0) break
                chunk[0] = value.toByte()
                n = 1
            }
            length += n
            if (length > maxBytes) return -1L
            out.write(chunk,0,n)
        }
    }
    if (length == 0L) return 0L
    if (length < 2880L) return -2L
    val first = ByteArray(80)
    DataInputStream(destination.inputStream()).use { it.readFully(first) }
    val card = String(first, Charsets.US_ASCII)
    return if (card.startsWith("SIMPLE  =") && card.substring(9).substringBefore('/').trim()=="T") length else -2L
}
