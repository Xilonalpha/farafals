package com.synthesis.engine.xilon

import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

private data class Event(val cycle: Int,val time: Double,val sigmaMinutes: Double,
                         val durationHours: Double,val physicalModelTime: Double)

/** Only an evaluation of published timings, not a circumbinary transit detector. */
fun main(args: Array<String>) {
    check(args.size == 1)
    val rows = File(args[0]).readLines().drop(1).map { line ->
        val (name, cycle, measured, error, duration) = line.split('\t')
        name to Event(cycle.toInt(),measured.toDouble(),error.toDouble(),duration.toDouble(),
            line.substringAfterLast('\t').toDouble())
    }.groupBy({it.first},{it.second})
    check(rows.mapValues { it.value.size } == mapOf("Kepler-47 b" to 24,"Kepler-47 d" to 6,"Kepler-47 c" to 4))
    for ((name, events) in rows) {
        check(events.zipWithNext().all { (a,b) -> a.cycle < b.cycle && a.time < b.time })
        check(events.all { it.sigmaMinutes > 0 && it.durationHours > 0 })
        // Early cycles only. Late events never change the constant ephemeris.
        val train = events.take(events.size/2)
        val late = events.drop(train.size)
        fun weight(e: Event) = 1.0 / (e.sigmaMinutes*e.sigmaMinutes)
        val sw = train.sumOf(::weight)
        val mx = train.sumOf { weight(it)*it.cycle } / sw
        val my = train.sumOf { weight(it)*it.time } / sw
        val period = train.sumOf { weight(it)*(it.cycle-mx)*(it.time-my) } /
            train.sumOf { weight(it)*(it.cycle-mx)*(it.cycle-mx) }
        val errors = late.map { (it.time - (my+period*(it.cycle-mx)))*24.0 }
        // Published model used the available photometry, including these late
        // epochs. Comparison is descriptive, not an independent training split.
        val modelErrors = late.map { (it.time-it.physicalModelTime)*24.0 }
        fun rms(v: List<Double>) = sqrt(v.sumOf { it*it }/v.size)
        val linearMisses = late.zip(errors).count { (e,d) -> abs(d) > e.durationHours/2 }
        val physicalMisses = late.zip(modelErrors).count { (e,d) -> abs(d) > e.durationHours/2 }
        check(linearMisses > 0)
        check(rms(errors) > rms(modelErrors))
        println("$name measured=${events.size} early_train=${train.size} late=${late.size} " +
            "period_linear_d=$period rms_linear_h=${rms(errors)} rms_published_model_h=${rms(modelErrors)} " +
            "late_window_misses_linear=$linearMisses published_model_window_misses=$physicalMisses")
    }
    println("OBSERVED_TIMING_BENCHMARK_NOT_BLIND_PHOTODYNAMICAL_SEARCH")
}
