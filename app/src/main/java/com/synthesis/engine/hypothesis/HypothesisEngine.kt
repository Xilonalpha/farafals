package com.synthesis.engine.hypothesis

import com.synthesis.domain.model.*
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HypothesisEngine @Inject constructor() {

    data class HypothesisResult(
        val title: String,
        val description: String,
        val evidenceCount: Int,
        val contradictionCount: Int,
        val confidence: Float,
        val discriminatingTests: List<DiscriminatingTest>,
        val status: HypothesisStatus
    )

    fun generateHypotheses(
        observations: List<Observation>,
        anomalies: List<Anomaly>,
        correlations: List<Correlation>
    ): List<Hypothesis> {
        val ids = (observations.map { it.investigationId } + anomalies.map { it.investigationId } + correlations.map { it.investigationId }).distinct()
        require(ids.size <= 1) { "Hypotheses must be evaluated separately per investigation" }
        val investigationId = ids.firstOrNull() ?: "default"
        return generateScoped(investigationId, observations, anomalies)
    }

    private fun generateScoped(investigationId: String, inputObservations: List<Observation>, inputAnomalies: List<Anomaly>): List<Hypothesis> {
        val observations = inputObservations.filter { it.measurement.value.isFinite() }.distinctBy { it.id }
        val observationIds = observations.map { it.id }.toSet()
        val anomalies = inputAnomalies.filter { it.observationId in observationIds && it.anomalyScore.isFinite() && it.anomalyScore in 0.0..100.0 }.distinctBy { it.observationId }
        val idPrefix = if (investigationId.isNotBlank()) "${investigationId}_" else ""

        // SYN-196: Explicit insufficient-data state when observations are empty
        if (observations.isEmpty()) {
            return listOf(
                Hypothesis(
                    id = "${idPrefix}hyp_insufficient_data",
                    investigationId = investigationId,
                    title = "Insufficient observational data",
                    description = "No observations were supplied to evaluate competing scientific hypotheses. Acquire calibrated data before scoring hypotheses.",
                    evidenceCount = 0,
                    contradictionCount = 0,
                    confidence = 0f,
                    discriminatingTests = listOf(
                        DiscriminatingTest(
                            name = "Acquire primary calibrated observations",
                            description = "Collect independent observations with verified timestamps and uncertainties",
                            expectedOutcome = "Minimum N >= 3 homogeneous observations per source",
                            estimatedTime = "Pending acquisition",
                            status = "PROPOSED_NOT_EXECUTED"
                        )
                    ),
                    status = HypothesisStatus.PENDING
                )
            )
        }

        val hypotheses = mutableListOf<Hypothesis>()

        // Hypothesis A: Known phenomenon (heuristic evidence balance, NOT a calibrated Bayesian posterior)
        val knownEvidence = 0 // No catalog comparison has been executed.
        val knownContradictions = 0 // An anomaly alone does not refute a known phenomenon.
        val knownConfidence = 0f

        hypotheses.add(
            Hypothesis(
                id = "${idPrefix}hyp_known",
                investigationId = investigationId,
                title = "Known phenomenon",
                description = "Heuristic working hypothesis: catalog consistency has not yet been evaluated (exploratory score, not a Bayesian posterior).",
                evidenceCount = knownEvidence,
                contradictionCount = knownContradictions,
                confidence = knownConfidence.coerceIn(0f, 100f),
                discriminatingTests = listOf(
                    DiscriminatingTest(
                        name = "Compare with historical records of similar events",
                        description = "Proposed catalog cross-check (not yet executed)",
                        expectedOutcome = "Consistency within reported measurement uncertainty",
                        estimatedTime = "Not estimated",
                        status = "PROPOSED_NOT_EXECUTED"
                    ),
                    DiscriminatingTest(
                        name = "Verify instrument calibration",
                        description = "Proposed calibration-log review (not yet executed)",
                        expectedOutcome = "Zero systematic drift above noise floor",
                        estimatedTime = "Not estimated",
                        status = "PROPOSED_NOT_EXECUTED"
                    )
                ),
                status = HypothesisStatus.PENDING
            )
        )

        // Hypothesis B: Previously unclassified phenomenon
        val unclassEvidence = anomalies.size // Follow-up triggers, not evidence of novelty.
        val unclassContradictions = 0
        val unclassConfidence = 0f // Novelty has not been tested.

        hypotheses.add(
            Hypothesis(
                id = "${idPrefix}hyp_unclass",
                investigationId = investigationId,
                title = "Previously unclassified phenomenon",
                description = "Heuristic working hypothesis: ${unclassEvidence} anomaly follow-up triggers warrant independent catalog cross-checking before claiming novelty.",
                evidenceCount = 0,
                contradictionCount = unclassContradictions,
                confidence = unclassConfidence.coerceIn(0f, 100f),
                discriminatingTests = listOf(
                    DiscriminatingTest(
                        name = "Obtain multi-wavelength observation",
                        description = "Proposed independent follow-up (not yet executed)",
                        expectedOutcome = "Signal reproduced independently across instruments",
                        estimatedTime = "Not estimated",
                        status = "PROPOSED_NOT_EXECUTED"
                    ),
                    DiscriminatingTest(
                        name = "Cross-reference with peer-reviewed catalogs",
                        description = "Proposed multi-database query (not yet executed)",
                        expectedOutcome = "No matching known astrophysical/geophysical source",
                        estimatedTime = "Not estimated",
                        status = "PROPOSED_NOT_EXECUTED"
                    )
                ),
                status = HypothesisStatus.PENDING
            )
        )

        // Hypothesis C: Measurement artifact (SYN-198, SYN-199: Do NOT treat absence of anomalies as proof
        // of measurement artifact, and do NOT treat generic correlations as refuting an artifact.)
        // Neither anomaly score nor different source IDs establish instrument artifacts or independent replication.
        val artifactEvidence = 0
        val artifactContradictions = 0
        val artifactConfidence = 0f

        hypotheses.add(
            Hypothesis(
                id = "${idPrefix}hyp_artifact",
                investigationId = investigationId,
                title = "Measurement artifact",
                description = "Heuristic working hypothesis: deviations may reflect calibration drift, missing uncertainty models, or pipeline systematics unless independently replicated.",
                evidenceCount = artifactEvidence,
                contradictionCount = artifactContradictions,
                confidence = artifactConfidence.coerceIn(0f, 100f),
                discriminatingTests = listOf(
                    DiscriminatingTest(
                        name = "Reprocess raw data with alternative pipeline",
                        description = "Proposed independent reduction check (not yet executed)",
                        expectedOutcome = "Deviation persists under independent calibration",
                        estimatedTime = "Not estimated",
                        status = "PROPOSED_NOT_EXECUTED"
                    ),
                    DiscriminatingTest(
                        name = "Check instrument health logs",
                        description = "Proposed telemetry audit (not yet executed)",
                        expectedOutcome = "Nominal thermal/pointing/readout state during epoch",
                        estimatedTime = "Not estimated",
                        status = "PROPOSED_NOT_EXECUTED"
                    )
                ),
                status = HypothesisStatus.PENDING
            )
        )

        // Hypothesis D: SYN-200: Do NOT diagnose data synchronization errors merely from weak correlations.
        // Only emit when observations explicitly lack verified event timestamps or mix coordinate frames.
        val missingEventTimeCount = observations.count { !it.timestampIsEventTime || it.timestamp <= 0L }
        val mixedFrames = observations.mapNotNull { it.location?.coordinateFrame }.distinct().size > 1
        if (missingEventTimeCount > 0 || mixedFrames) {
            hypotheses.add(
                Hypothesis(
                    id = "${idPrefix}hyp_sync",
                    investigationId = investigationId,
                    title = "Timestamp / coordinate frame heterogeneity",
                    description = "Metadata check detected $missingEventTimeCount records without verified event timestamps" +
                        (if (mixedFrames) " and mixed spatial reference frames; this alone does not establish a synchronization error." else "."),
                    evidenceCount = 0,
                    contradictionCount = 0,
                    confidence = 0f,
                    discriminatingTests = listOf(
                        DiscriminatingTest(
                            name = "Verify UTC/BJD timestamps and reference frames across sources",
                            description = "Proposed metadata provenance audit (not yet executed)",
                            expectedOutcome = "Consistent event epoch and coordinate frame per comparison",
                            estimatedTime = "Not estimated",
                            status = "PROPOSED_NOT_EXECUTED"
                        )
                    ),
                    status = HypothesisStatus.PENDING
                )
            )
        }

        return hypotheses
    }

    fun generateNextActions(hypotheses: List<Hypothesis>): List<String> {
        if (hypotheses.isEmpty()) return listOf("Obtain additional independent calibrated observations")
        return hypotheses.flatMap { hypothesis ->
            hypothesis.discriminatingTests.filter { it.status == "PROPOSED_NOT_EXECUTED" }.map { it.name }
        }.distinct()
    }
}
