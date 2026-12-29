package com.synthesis.domain.model.validation

import com.synthesis.engine.validation.TessPointingAudit

enum class ValidationStatus {
    VALIDATED_HIGH_CONFIDENCE,
    SECTOR_CORRECTED,
    SUSPECTED_ECLIPSING_BINARY,
    NEEDS_FOLLOW_UP
}

data class ValidationCheck(
    val checkName: String,
    val passed: Boolean,
    val summary: String
)

data class PreReportValidationDossier(
    val ticId: String,
    val candidateName: String,
    val checks: List<ValidationCheck>,
    val overallConfidenceScore: Float,
    val readyForExoFopSubmission: Boolean,
    val dossierSummary: String,
    val overallStatus: ValidationStatus = ValidationStatus.NEEDS_FOLLOW_UP,
    val validationScore: Float = overallConfidenceScore,
    val sanitizedSectorLabel: String = "",
    val warnings: List<String> = emptyList(),
    val heasarcAudit: TessPointingAudit = TessPointingAudit()
)
