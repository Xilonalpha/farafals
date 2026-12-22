package com.synthesis.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.synthesis.domain.model.xilon.PureTicCandidate

@Entity(
    tableName = "pure_tic_candidates",
    primaryKeys = ["ticId", "sector", "name", "sourceKey"]
)
data class PureTicEntity(
    val ticId: String,
    val name: String,
    val sector: String,
    val apparentMag: Double,
    val estimatedPeriodDays: Double?,
    val transitDurationHours: Double,
    val transitDepthPpm: Double,
    val stellarTeffK: Double,
    val stellarRadiusSun: Double,
    val stellarMassSun: Double,
    val distancePc: Double,
    val discoveryOrigin: String,
    val whyNoToi: String,
    val potentialPlanetaryType: String,
    val isInHabitableZone: Boolean,
    val scientificPriority: String,
    val scientificNotes: String,
    val isLiveIngested: Boolean = false,
    val ingestionTimestamp: Long = System.currentTimeMillis(),
    val snrSigma: Double? = null,
    val profileSymmetryDeltaSigma: Double? = null,
    val raDeg: Double? = null,
    val decDeg: Double? = null,
    val sourceKey: String = "",
    val officialToiId: String? = null,
    val toiCatalogRadiusEarth: Double? = null,
    val toiCatalogTeqK: Double? = null,
    val toiCatalogInsolation: Double? = null,
    val toiCatalogRowUpdated: String? = null
) {
    fun toDomainModel(): PureTicCandidate {
        val decodedMag = if (!apparentMag.isFinite() || apparentMag <= MISSING_SENTINEL_THRESHOLD) Double.NaN else apparentMag
        val decodedSnr = if (snrSigma == null || !snrSigma.isFinite() || snrSigma <= 0.0) Double.NaN else snrSigma
        val decodedSym = if (profileSymmetryDeltaSigma == null || !profileSymmetryDeltaSigma.isFinite() || profileSymmetryDeltaSigma < 0.0) Double.NaN else profileSymmetryDeltaSigma
        val decodedRa = if (raDeg == null || !raDeg.isFinite() || raDeg < 0.0 || raDeg >= 360.0) Double.NaN else raDeg
        val decodedDec = if (decDeg == null || !decDeg.isFinite() || decDeg !in -90.0..90.0) Double.NaN else decDeg
        return PureTicCandidate(
            ticId = ticId,
            name = name,
            sector = sector,
            tmag = decodedMag,
            apparentMag = decodedMag,
            periodDays = estimatedPeriodDays.positive(),
            estimatedPeriodDays = estimatedPeriodDays.positive(),
            transitDurationHours = transitDurationHours,
            transitDepthPpm = transitDepthPpm,
            snr = decodedSnr,
            snrSigma = decodedSnr,
            isHabitableZone = isInHabitableZone,
            isInHabitableZone = isInHabitableZone,
            raDeg = decodedRa,
            decDeg = decodedDec,
            stellarTeffK = stellarTeffK,
            stellarRadiusSun = stellarRadiusSun,
            stellarMassSun = stellarMassSun,
            distancePc = distancePc,
            discoveryOrigin = discoveryOrigin,
            whyNoToi = whyNoToi,
            potentialPlanetaryType = potentialPlanetaryType,
            scientificPriority = scientificPriority,
            scientificNotes = scientificNotes,
            isLiveIngested = isLiveIngested,
            ingestionTimestamp = ingestionTimestamp,
            profileSymmetryDeltaSigma = decodedSym,
            candidateKey = sourceKey.ifBlank {
                com.synthesis.domain.model.xilon.localTicKey(ticId,sector,name,estimatedPeriodDays)
            },
            officialToiId = officialToiId,
            toiCatalogRadiusEarth = toiCatalogRadiusEarth.positive(),
            toiCatalogTeqK = toiCatalogTeqK.positive(),
            toiCatalogInsolation = toiCatalogInsolation.positive(),
            toiCatalogRowUpdated = toiCatalogRowUpdated,
            hasValidCoordinates = decodedRa.isFinite() && decodedDec.isFinite() && decodedRa >= 0.0 && decodedRa < 360.0 && decodedDec in -90.0..90.0,
            tmagAvailable = decodedMag.isFinite(),
            snrMeasured = decodedSnr.isFinite() && decodedSnr > 0.0,
            symmetryMeasured = decodedSym.isFinite()
        )
    }

    companion object {
        private fun Double?.positive() = this?.takeIf { it.isFinite() && it > 0.0 }
        const val MISSING_SENTINEL = -999.0
        private const val MISSING_SENTINEL_THRESHOLD = -900.0

        fun fromDomainModel(candidate: PureTicCandidate): PureTicEntity = PureTicEntity(
            ticId = candidate.ticId,
            sourceKey = if (candidate.isLiveIngested) candidate.candidateKey else "",
            name = candidate.name,
            sector = candidate.sector,
            apparentMag = if (candidate.tmagAvailable && candidate.apparentMag.isFinite()) candidate.apparentMag else MISSING_SENTINEL,
            estimatedPeriodDays = candidate.estimatedPeriodDays.positive(),
            officialToiId = candidate.officialToiId,
            toiCatalogRadiusEarth = candidate.toiCatalogRadiusEarth.positive(),
            toiCatalogTeqK = candidate.toiCatalogTeqK.positive(),
            toiCatalogInsolation = candidate.toiCatalogInsolation.positive(),
            toiCatalogRowUpdated = candidate.toiCatalogRowUpdated?.takeIf { it.isNotBlank() },
            transitDurationHours = candidate.transitDurationHours,
            transitDepthPpm = candidate.transitDepthPpm,
            stellarTeffK = candidate.stellarTeffK,
            stellarRadiusSun = candidate.stellarRadiusSun,
            stellarMassSun = candidate.stellarMassSun,
            distancePc = candidate.distancePc,
            discoveryOrigin = candidate.discoveryOrigin,
            whyNoToi = candidate.whyNoToi,
            potentialPlanetaryType = candidate.potentialPlanetaryType,
            isInHabitableZone = candidate.isInHabitableZone,
            scientificPriority = candidate.scientificPriority,
            scientificNotes = candidate.scientificNotes,
            isLiveIngested = candidate.isLiveIngested,
            ingestionTimestamp = candidate.ingestionTimestamp,
            snrSigma = if (candidate.snrMeasured && candidate.snrSigma.isFinite() && candidate.snrSigma > 0.0) candidate.snrSigma else null,
            profileSymmetryDeltaSigma = if (candidate.symmetryMeasured && candidate.profileSymmetryDeltaSigma.isFinite() && candidate.profileSymmetryDeltaSigma >= 0.0) candidate.profileSymmetryDeltaSigma else null,
            raDeg = if (candidate.hasValidCoordinates && candidate.raDeg.isFinite() && candidate.raDeg >= 0.0 && candidate.raDeg < 360.0) candidate.raDeg else null,
            decDeg = if (candidate.hasValidCoordinates && candidate.decDeg.isFinite() && candidate.decDeg in -90.0..90.0) candidate.decDeg else null
        )
    }
}
