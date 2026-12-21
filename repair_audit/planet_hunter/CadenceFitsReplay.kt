package com.synthesis.engine.xilon

import java.io.File

fun main(files: Array<String>) {
    check(files.size == 2)
    val engine = Engine()
    for ((i, filename) in files.withIndex()) {
        val expected = if (i == 0) 120 else 20
        val wrongCadence = if (i == 0) 20 else 120
        val table = checkNotNull(engine.parseTessFitsLightCurve(File(filename).readBytes()))
        check(table.sector == 109 && table.headerTicId?.trim()?.toLongOrNull() == 590241L)
        check(table.fluxColumnName == "PDCSAP_FLUX" && table.qualityFlagStatus == "FILTERED_QUALITY_ZERO")
        check(matchesTessCadence(table.nativeCadenceSeconds, expected))
        check(!matchesTessCadence(table.nativeCadenceSeconds, wrongCadence))
        check(table.times.size > 200 && table.times.first() < table.times.last())
        val analyzed = engine.detrendLightCurve(table.times, table.fluxes, table.fluxErrors)
        val spacing = checkNotNull(tessAnalyzedMedianSpacingSeconds(analyzed))
        check(spacing > 300 && spacing < 600)
        check(tessAnalyzedMedianSpacingSeconds(analyzed.reversed()) == null)
        println("BLS_INPUT_SPACING TIC=590241 native_sec=$expected analyzed_n=${analyzed.size} median_BLS_spacing_sec=$spacing")
        println("REAL_S109_FITS_HEADER TIC=590241 TIMEDEL_sec=${table.nativeCadenceSeconds} " +
            "validCadences=${table.times.size} start_BTJD=${table.times.first()} end_BTJD=${table.times.last()}")
    }
    println("SAME_TARGET_SAME_SECTOR_NOT_INDEPENDENT_VALIDATION")
}
