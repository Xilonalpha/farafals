package com.synthesis.engine.xilon
import java.nio.ByteBuffer
import java.nio.ByteOrder
internal fun validFitsChecksum(bytes: ByteArray, start: Int, end: Int): Boolean {
    val data = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
    return validFitsChecksum(bytes.size, start, end, {}, data::getInt)
}

private inline fun validFitsChecksum(
    size: Int, start: Int, end: Int, checkActive: () -> Unit, readInt: (Int) -> Int,
): Boolean {
    if (start < 0 || end > size || end <= start || (end - start) % 2880 != 0) return false
    var sum = 0L
    for (i in start until end step 4) {
        if (((i - start) and 65_535) == 0) checkActive()
        sum += (readInt(i).toLong() and 0xffffffffL)
        sum = (sum and 0xffffffffL) + (sum ushr 32)
    }
    return sum == 0xffffffffL
}

internal data class TessClock(val reference: Double, val scale: Double, val offset: Double) {
    fun btjd(raw: Double) = raw * scale + offset
}

internal fun tessClock(h: Map<String, String>, unit: String): TessClock? {
    fun number(k: String, default: Double? = null): Double? {
        val raw = h[k] ?: return default
        return raw.replace('D','E').replace('d','e').toDoubleOrNull()?.takeIf { it.isFinite() }
    }
    fun scaleOf(u: String) = when (u.trim().lowercase()) {
        "d", "day", "days" -> 1.0
        "s", "sec", "second", "seconds" -> 1.0 / 86400.0
        "h", "hour", "hours" -> 1.0 / 24.0
        else -> null
    }
    if (h["TIMESYS"]?.uppercase() != "TDB") return null
    if (h["TIMEREF"]?.uppercase()?.let { it !in setOf("SOLARSYSTEM", "BARYCENTER") } == true) return null
    val ref = number("BJDREFI") ?: return null
    val fraction = number("BJDREFF", 0.0) ?: return null
    val zero = number("TIMEZERO", 0.0) ?: return null
    if (number("TIMEOFFS", 0.0) != 0.0) return null
    val namedBtjd = unit.lowercase().filterNot { it.isWhitespace() } in
        setOf("bjd-2457000,days", "bjd-2457000,day", "btjd")
    if (namedBtjd && (ref != 2457000.0 || fraction != 0.0)) return null
    val scale = if (namedBtjd) 1.0 else scaleOf(unit) ?: return null
    if ("TIMEUNIT" in h && scaleOf(h.getValue("TIMEUNIT")) != scale) return null
    val offset = (ref - 2457000.0) + fraction + zero * scale
    return if (offset.isFinite()) TessClock(ref, scale, offset) else null
}

