package com.synthesis.service.worker

/** Resource-limited review routing, not a significance threshold or a promotion rule.
 * A fixed A/B repeat supports investigating a morphology warning; it cannot clear it.
 * The current physical models are native first-pass diagnostics; residual and grouped
 * exposures stay on their original pathways until independently validated.
 */
internal enum class HunterEclipseReviewScope {
    PHYSICS_AND_SPATIAL_REVIEW_ONLY,
    PHYSICS_ONLY_FIXED_HOLDOUT_NOT_REPEATED,
    NOT_APPLICABLE;

    companion object {
        fun select(native: Boolean, pass: Int, reason: HunterStatus.Kind,
                   passesExistingHoldout: Boolean): HunterEclipseReviewScope {
            if (!native || pass != 1 || reason !in setOf(HunterStatus.Kind.A_ECLIPSE_WARNING,
                    HunterStatus.Kind.B_ECLIPSE_WARNING)) return NOT_APPLICABLE
            return if (passesExistingHoldout) PHYSICS_AND_SPATIAL_REVIEW_ONLY
                else PHYSICS_ONLY_FIXED_HOLDOUT_NOT_REPEATED
        }
    }
}
