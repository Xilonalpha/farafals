package com.synthesis.ui.screens.xilon

import android.content.Context
import com.synthesis.R
import com.synthesis.service.worker.HunterStatus

internal fun HunterStatus.localizedText(localizedContext: Context): String {
    val resource = when (kind) {
        HunterStatus.Kind.IDLE -> R.string.hunter_idle
        HunterStatus.Kind.SCHEDULED -> R.string.hunter_scheduled
        HunterStatus.Kind.PERIODIC_OFF -> R.string.hunter_periodic_off
        HunterStatus.Kind.QUEUED -> R.string.hunter_queued
        HunterStatus.Kind.MANUAL_STOPPED -> R.string.hunter_manual_stopped
        HunterStatus.Kind.TIMEOUT -> R.string.hunter_timeout
        HunterStatus.Kind.SOURCE_FAILED -> R.string.hunter_source_failed
        HunterStatus.Kind.INDEX -> R.string.hunter_index
        HunterStatus.Kind.SOURCE_CHANGED -> R.string.hunter_source_changed
        HunterStatus.Kind.EXHAUSTED -> R.string.hunter_exhausted
        HunterStatus.Kind.ANALYZING -> R.string.hunter_analyzing
        HunterStatus.Kind.A_BELOW_THRESHOLD -> R.string.hunter_a_below_threshold
        HunterStatus.Kind.A_ECLIPSE_WARNING -> R.string.hunter_a_eclipse_warning
        HunterStatus.Kind.OVERLAPPING -> R.string.hunter_overlapping
        HunterStatus.Kind.B_INVALID_PREDICTION -> R.string.hunter_b_invalid_prediction
        HunterStatus.Kind.B_NO_COVERAGE -> R.string.hunter_b_no_coverage
        HunterStatus.Kind.B_CONTROL_ALERT -> R.string.hunter_b_control_alert
        HunterStatus.Kind.B_CONTROL_UNCOVERED -> R.string.hunter_b_control_uncovered
        HunterStatus.Kind.B_NOT_RECOVERED -> R.string.hunter_b_not_recovered
        HunterStatus.Kind.B_PARTIAL -> R.string.hunter_b_partial
        HunterStatus.Kind.B_ONE_EVENT -> R.string.hunter_b_one_event
        HunterStatus.Kind.B_REPEATED -> R.string.hunter_b_repeated
        HunterStatus.Kind.B_OTHER -> R.string.hunter_b_other
        HunterStatus.Kind.B_ECLIPSE_WARNING -> R.string.hunter_b_eclipse_warning
        HunterStatus.Kind.KNOWN_TARGET -> R.string.hunter_known_target
        HunterStatus.Kind.REVIEW_SAVED -> R.string.hunter_review_saved
        HunterStatus.Kind.TCE_REDETECTED -> R.string.hunter_tce_redetected
        HunterStatus.Kind.ARCHIVE_REDETECTED -> R.string.hunter_archive_redetected
        HunterStatus.Kind.RESIDUAL_INSUFFICIENT -> R.string.hunter_residual_insufficient
        HunterStatus.Kind.RESIDUAL_SPLIT_FAILED -> R.string.hunter_residual_split_failed
        HunterStatus.Kind.RESIDUAL_WORK_LIMIT -> R.string.hunter_residual_work_limit
        HunterStatus.Kind.KNOWN_UNCONFIRMED -> R.string.hunter_tce_known_unconfirmed
        HunterStatus.Kind.CATALOGUED_HOST -> R.string.hunter_tce_catalogued_host
        HunterStatus.Kind.NO_CATALOG_MATCH -> R.string.hunter_tce_no_match
        HunterStatus.Kind.CAMPAIGN_OUT_OF_SCOPE -> R.string.hunter_campaign_outside
        HunterStatus.Kind.CAMPAIGN_UNVERIFIED -> R.string.hunter_campaign_unverified
        HunterStatus.Kind.HARMONIC_REVIEW -> R.string.hunter_campaign_harmonic
        HunterStatus.Kind.CATALOG_EVENT_UNRESOLVED -> R.string.hunter_campaign_unresolved
        HunterStatus.Kind.MONO_SCREEN_REVIEW -> R.string.hunter_campaign_mono_positive
        HunterStatus.Kind.MONO_SCREEN_UNRESOLVED -> R.string.hunter_campaign_mono_other
        HunterStatus.Kind.DUPLICATE_REVIEW -> R.string.hunter_duplicate_review
        HunterStatus.Kind.FITS_GONE -> R.string.hunter_fits_gone
        HunterStatus.Kind.FITS_INVALID -> R.string.hunter_fits_invalid
        HunterStatus.Kind.FITS_UNVERIFIED -> R.string.hunter_fits_unverified
        HunterStatus.Kind.FITS_TOO_FEW -> R.string.hunter_fits_too_few
        HunterStatus.Kind.UNKNOWN -> R.string.hunter_unknown
    }
    return localizedContext.getString(resource, *arguments.toTypedArray())
}
