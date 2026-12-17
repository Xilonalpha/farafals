package com.synthesis.domain.model.xilon

/**
 * Verified TIC v8.2 stellar dossier for TIC 167418703.
 * Scientifically audited: faint star (Tmag = 16.695) with no locally supplied verified transit; archive absence is not established.
 * All fabricated transit values (4200 ppm / 9.8 sigma / 380 ppm RMS) have been removed.
 */
data class Tic167418703ReportData(
    val ticId: String = "167418703",
    val tessMag: Double? = 16.695,
    val dataSource: String = "ExoFOP-TESS TIC v8.2 (snapshot static)",
    val archiveQueryStatus: String? = null,
    val archiveVerifiedAtIso: String? = null,
    val transitObservationalParameters: TransitObsParams = TransitObsParams(),
    val hostStellarProperties: StellarProps = StellarProps(),
    val derivedPlanetaryCharacteristics: PlanetaryProps = PlanetaryProps()
) {
    data class TransitObsParams(
        val periodDays: Double = 0.0,
        val durationHours: Double = 0.0,
        val depthPpm: Double = 0.0,
        val depthPpt: Double = 0.0,
        val transitSnrSigma: Double = 0.0,
        val profileSymmetryDeltaSigma: Double? = null
    )

    data class StellarProps(
        val starRadiusSolar: Double = 0.778,
        val starMassSolar: Double = 0.88,
        val starTeffKelvin: Double = 5198.0
    )

    data class PlanetaryProps(
        val planetRadiusEarth: Double = 0.0,
        val estimatedMassEarth: Double = 0.0,
        val equilibriumTempKelvin: Double = 0.0,
        val bulkDensityGCm3: Double = 0.0
    )

    companion object {
        val DEFAULT = Tic167418703ReportData()
    }
}

data class Tic167418703PhotometryPoint(
    val phaseHours: Double,
    val normalizedFlux: Double,
    val modelFlux: Double,
    val depthPpm: Double
)

data class Tic167418703SymmetryPoint(
    val timeFromMidTransitHours: Double,
    val ingressFlux: Double,
    val egressMirroredFlux: Double,
    val deltaFlux: Double
)

/**
 * Does NOT generate synthetic photometry for TIC 167418703 because no real light curve is supplied to this generator.
 */
object Tic167418703PhotometryGenerator {
    fun generateTransitPoints(data: Tic167418703ReportData = Tic167418703ReportData.DEFAULT): List<Tic167418703PhotometryPoint> =
        emptyList()

    fun generateSymmetryPoints(data: Tic167418703ReportData = Tic167418703ReportData.DEFAULT): List<Tic167418703SymmetryPoint> =
        emptyList()
}
