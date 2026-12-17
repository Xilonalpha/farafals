package com.synthesis.domain.model.exoplanet

import com.synthesis.domain.model.ExoplanetCandidate
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector

enum class LifeDetectionDomain(
    val title: String,
    val icon: ImageVector
) {
    ALL("Toate Domeniile", Icons.Default.Public),
    EXTRASOLAR_HABITABLE("Exoplanete Telurice HZ", Icons.Default.Public),
    SOLAR_SYSTEM_OCEAN("Lumi Abisale Sistem Solar", Icons.Default.Water),
    TECHNOSIGNATURE_SETI("Anomalii Tehnosemnături", Icons.Default.Radio),
    EXOTIC_ATMOSPHERE("Atmosfere Exotice", Icons.Default.Cloud)
}

enum class ColdLevel(
    val levelNumber: Int,
    val title: String,
    val description: String
) {
    LEVEL_1(1, "Nivel 1: Posibilitate Cunoscută", "Mediu fizic teoretic capabil să susțină viața."),
    LEVEL_2(2, "Nivel 2: Habitabilitate Confirmată", "Condiții de temperatură și apă lichidă confirmate empiric."),
    LEVEL_3(3, "Nivel 3: Bio-Semnătură Candidată", "Anomalie chimică sau spectrală incompatibilă cu modelele abiotice."),
    LEVEL_4(4, "Nivel 4: Verificare Multi-Instrument", "Confirmare independentă prin telescoape spațiale și terestre."),
    LEVEL_5(5, "Nivel 5: Amprentă Biologică Confirmată", "Consens științific internațional privind existența vieții extraterestre.")
}

data class ColdLevelStep(
    val levelNumber: Int = 1,
    val title: String = "Nivel $levelNumber",
    val isAchieved: Boolean = false,
    val statusSummary: String = "",
    val evidenceDetails: String = ""
)

enum class TelemetryDataOrigin {
    OBSERVATION,
    PUBLISHED_SUMMARY,
    SYNTHETIC_MODEL,
    UNSPECIFIED
}

data class RealTelemetryPoint(
    val wavelengthMicrons: Double,
    val signalIntensity: Double,
    val isBiomarkerPeak: Boolean = false,
    val moleculeName: String? = null,
    val xLabel: String? = null,
    val signalUncertainty: Double? = null,
    val intensityUnit: String? = null,
    val provenanceSource: String? = null,
    val dataOrigin: TelemetryDataOrigin = TelemetryDataOrigin.UNSPECIFIED
)

data class ExtraterrestrialTarget(
    val id: String,
    val targetName: String,
    val domain: LifeDetectionDomain,
    val missionFacility: String,
    val locationOrCoordinates: String,
    val currentColdLevel: ColdLevel,
    val primaryCandidateSignal: String,
    val detectedMolecules: List<AtmosphericMolecule> = emptyList(),
    val scientificExplanation: String,
    val whyConfirmationsNeeded: String,
    val nextConfirmationStep: String,
    val spectralAxisUnit: String = "μm",
    val spectralIntensityUnit: String? = null,
    val spectralProvenanceNote: String? = null,
    val spectralDataOrigin: TelemetryDataOrigin = TelemetryDataOrigin.UNSPECIFIED,
    val spectralProfile: List<RealTelemetryPoint> = emptyList(),
    val coldSteps: List<ColdLevelStep> = emptyList(),
    val officialNasaSourceDoi: String? = null
)

data class ActiveTelescopeTelemetry(
    val telescopeName: String,
    val primaryAstrobiologyInstrument: String,
    val currentTarget: String,
    val status: String,
    val isLiveConnected: Boolean = false
)

data class LiveAstrobiologySyncResult(
    val totalLiveTargetsQueried: Int = 0,
    val statusMessage: String = "Neinterogat — apasă Sincronizează NASA TAP",
    val liveQueriedExoplanets: List<ExoplanetCandidate> = emptyList()
)
