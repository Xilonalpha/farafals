package com.synthesis.transit.audit

import com.synthesis.engine.exoplanet.TransitSkyRadarEngine
import java.time.Instant
import java.time.LocalDate

/** External validation harness; not used by the app. */
fun main() {
    val radar = TransitSkyRadarEngine()
    for ((id, ra, dec) in listOf(
        Triple("TOI-700-e", "97.0957165", "-65.5786149"),
        Triple("TOI-1231-b", "156.7472600", "-52.4678724"),
        Triple("TOI-1895.01", "243.7134590", "-81.6805970")
    )) {
        val start = LocalDate.parse("2026-01-01")
        for (day in 0L..364L) {
            val utc = start.plusDays(day).toString() + "T12:00:00Z"
            println("$id\t$utc\t$ra\t$dec\t${radar.computeTargetBtjd(Instant.parse(utc).toEpochMilli(), ra, dec)}")
        }
    }
}
