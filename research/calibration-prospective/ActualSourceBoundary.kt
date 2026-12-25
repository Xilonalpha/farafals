package com.synthesis.engine.xilon

/** Existing synthetic time grid, no extra simulation, no assumed scientific detection. */
fun main() {
    experimental.hunter.main()
    val times = listOf(0.0, 0.1, 0.2, 0.3, 2.0, 2.1, 2.2, 2.3)
    val rows = times.filterIndexed { i,_ -> i != 2 }.map { RawFitsCadence(it, 1.0, 1.0) }
    val insufficient = Engine().runBoxLeastSquares(rows, 0.6, 2.0, exactGridPoints = 4)
    check(!insufficient.isSignificant && insufficient.maximumSignalResidue == null && insufficient.diagnosticBox == null)
    val predicted = predictSector(emptyList(), 0.0, 1.0, 2.0, 0.001)
    check(predicted.status == "NO_COVERAGE")
    println("ACTUAL_SOURCE_BOUNDARY_PASS; NOT_FULL_WORKER_PARITY")
}
