package com.synthesis.engine.xilon
internal object HunterResiduals {
    fun requiredEvents(pass: Int): Int = if (pass == 1) 3 else 4
    fun coveragePass(pass: Int, covered: Int): Boolean = covered >= requiredEvents(pass)
    fun passesRepeat(pass: Int, held: SectorCheck): Boolean =
        PlanetHunterPolicy.repeatPass(held.status, held.covered, held.supported, held.hasControlCoverage, held.control) &&
            coveragePass(pass, held.covered)
}
