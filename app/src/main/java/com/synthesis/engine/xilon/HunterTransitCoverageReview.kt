package com.synthesis.engine.xilon

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.round

/** Descriptive only: ExoVetter e752373, transit_coverage.calc_coverage and
 * the Rubble component of leo.chases_rubble. No Leo SES/MES/CHI or veto. */
internal object HunterTransitCoverageReview {
    fun evaluate(times: Sequence<Double>, period: Double, epoch: Double, hours: Double,
                 checkActive: () -> Unit = {}): JSONObject? {
        if (!period.isFinite() || period <= 0 || !epoch.isFinite() || !hours.isFinite()) return null
        val duration = hours / 24
        val off = duration / period
        if (!(off > 0 && off < 0.5)) return null
        val low = 0.5 - off
        val high = 0.5 + off
        val width = (high - low) / 10
        if (!(width > 0)) return null
        val bins = IntArray(10)
        val events = sortedMapOf<Long, MutableList<Double>>()
        val withTransit = hashSetOf<Long>()
        var anchor = Double.NaN
        var last = Double.NEGATIVE_INFINITY
        var n = 0
        for (t in times) {
            if (n % 2048 == 0) checkActive()
            if (!t.isFinite() || t <= last) return null
            if (n == 0) anchor = epoch + floor((t - epoch) / period) * period
            val x = t - anchor
            val fold = x / period
            if (!fold.isFinite() || fold >= Long.MAX_VALUE.toDouble() || fold <= Long.MIN_VALUE.toDouble()) return null
            val phase = (x + 0.5 * period) % period / period
            if (phase > low && phase <= high) {
                var j = floor((phase - low) / (high - low) * 10).toInt().coerceIn(0, 9)
                if (j > 0 && phase < low + j * width) j--
                if (j < 9 && phase >= low + (j + 1) * width) j++
                bins[j]++
            }
            var centered = (x % period) / period
            if (centered < 0) centered += 1
            if (centered > 0.5) centered -= 1
            if (abs(centered) < 2 * off) {
                val k = round(fold).toLong()
                events.getOrPut(k) { mutableListOf() }.add(t)
                if (abs(centered) < 0.5 * off) withTransit.add(k)
            }
            last = t
            n++
        }
        if (n == 0) return null
        val rubble = JSONArray()
        for ((k, event) in events) {
            checkActive()
            if (k !in withTransit) continue
            val gaps = DoubleArray(event.size - 1) { event[it + 1] - event[it] }
            gaps.sort()
            val median = if (gaps.isEmpty()) Double.NaN else
                (gaps[(gaps.size - 1) / 2] + gaps[gaps.size / 2]) / 2
            val ratio = event.size / (4 * duration / median)
            rubble.put(JSONObject().put("centerBtjd", anchor + period * k)
                .put("sampledCadenceCentersWithinTwoDurations", event.size)
                .put("observedToExpectedCadenceRatio", ratio.takeIf(Double::isFinite) ?: JSONObject.NULL))
        }
        return JSONObject().put("cadences", n).put("equivalentEpochBtjd", anchor)
            .put("phaseCoverage", bins.count { it > 0 } / 10.0)
            .put("phaseBinCounts", JSONArray(bins.toList())).put("sampledEventsRubble", rubble)
    }
}
