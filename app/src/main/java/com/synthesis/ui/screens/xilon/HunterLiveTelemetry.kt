package com.synthesis.ui.screens.xilon

import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.work.WorkInfo
import com.synthesis.R
import com.synthesis.service.worker.HunterDownloadProduct
import com.synthesis.service.worker.HunterExecutionSnapshot
import com.synthesis.service.worker.HunterRunPhase
import com.synthesis.service.worker.HunterRunSource
import java.text.DateFormat
import java.util.Date

/**
 * Distinguish the foreground runner from Android's scheduling state. A queued
 * WorkInfo is not evidence that a download started or that quota is the cause.
 */
@Composable
internal fun HunterLiveTelemetry(
    strings: Context,
    data: HunterExecutionSnapshot,
    manual: WorkInfo?,
    periodic: WorkInfo?,
) {
    Text(strings.getString(R.string.hunter_exec_header), style = MaterialTheme.typography.titleSmall)
    val phaseResource = when (data.phase) {
        HunterRunPhase.IDLE -> R.string.hunter_exec_idle
        HunterRunPhase.QUEUED -> R.string.hunter_exec_queued
        HunterRunPhase.STARTING -> R.string.hunter_exec_starting
        HunterRunPhase.DOWNLOADING -> R.string.hunter_exec_downloading
        HunterRunPhase.ANALYZING -> when (data.product) {
            HunterDownloadProduct.INDEX_A -> R.string.hunter_exec_validate_index_a
            HunterDownloadProduct.INDEX_B -> R.string.hunter_exec_validate_index_b
            else -> R.string.hunter_exec_analyzing
        }
        HunterRunPhase.PAUSED -> R.string.hunter_exec_paused
        HunterRunPhase.COMPLETE -> R.string.hunter_exec_complete
        HunterRunPhase.STOPPED -> R.string.hunter_exec_stopped
        HunterRunPhase.FAILED -> R.string.hunter_exec_failed
    }
    Text(strings.getString(phaseResource), modifier = Modifier.testTag("planet_hunter_execution_phase"))
    val sourceResource = when (data.source) {
        HunterRunSource.MANUAL_FOREGROUND -> R.string.hunter_exec_fg
        HunterRunSource.MANUAL_WORK -> R.string.hunter_exec_manual_work
        HunterRunSource.PERIODIC_WORK -> R.string.hunter_exec_periodic
        null -> null
    }
    if (sourceResource != null) Text(strings.getString(sourceResource))
    val work = when (data.source) {
        HunterRunSource.MANUAL_FOREGROUND -> null
        HunterRunSource.MANUAL_WORK -> manual
        HunterRunSource.PERIODIC_WORK -> periodic
        null -> manual?.takeUnless { it.state.isFinished } ?: periodic ?: manual
    }
    if (work != null) {
        val label = when (work.state) {
            WorkInfo.State.ENQUEUED -> R.string.hunter_exec_wm_enqueued
            WorkInfo.State.RUNNING -> R.string.hunter_exec_wm_running
            WorkInfo.State.BLOCKED -> R.string.hunter_exec_wm_blocked
            WorkInfo.State.SUCCEEDED -> R.string.hunter_exec_wm_success
            WorkInfo.State.FAILED -> R.string.hunter_exec_failed
            WorkInfo.State.CANCELLED -> R.string.hunter_exec_wm_cancelled
        }
        Text(strings.getString(R.string.hunter_exec_wm, strings.getString(label)),
            modifier = Modifier.testTag("planet_hunter_workmanager_state"))
    }
    val reason = data.stopReason ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) work?.stopReason else null
    if (reason != null && reason != WorkInfo.STOP_REASON_NOT_STOPPED) {
        val label = when (reason) {
            WorkInfo.STOP_REASON_CONSTRAINT_CONNECTIVITY -> R.string.hunter_exec_wait_network
            WorkInfo.STOP_REASON_CONSTRAINT_STORAGE_NOT_LOW -> R.string.hunter_exec_wait_storage
            WorkInfo.STOP_REASON_QUOTA -> R.string.hunter_exec_wait_quota
            WorkInfo.STOP_REASON_TIMEOUT -> R.string.hunter_exec_wait_timeout
            WorkInfo.STOP_REASON_DEVICE_STATE,
            WorkInfo.STOP_REASON_CONSTRAINT_BATTERY_NOT_LOW,
            WorkInfo.STOP_REASON_CONSTRAINT_CHARGING -> R.string.hunter_exec_wait_power
            else -> null
        }
        Text(if (label == null) strings.getString(R.string.hunter_exec_wait_platform, reason)
             else strings.getString(label), modifier = Modifier.testTag("planet_hunter_wait_reason"))
    } else if (work?.state == WorkInfo.State.ENQUEUED || data.phase == HunterRunPhase.QUEUED) {
        Text(strings.getString(R.string.hunter_exec_wait_unspecified),
            modifier = Modifier.testTag("planet_hunter_wait_reason"))
    }
    data.tic?.let { Text(strings.getString(R.string.hunter_exec_current_tic, it),
        modifier = Modifier.testTag("planet_hunter_current_tic")) }
    if (data.phase == HunterRunPhase.DOWNLOADING ||
        (data.phase == HunterRunPhase.PAUSED && data.product != null && data.bytesDownloaded > 0)) {
        val resource = when (data.product) {
            HunterDownloadProduct.INDEX_A -> R.string.hunter_exec_product_index_a
            HunterDownloadProduct.INDEX_B -> R.string.hunter_exec_product_index_b
            HunterDownloadProduct.ECLIPSING_BINARY_CATALOGUE -> R.string.hunter_exec_product_eb
            HunterDownloadProduct.FITS_A -> R.string.hunter_exec_product_fits_a
            HunterDownloadProduct.FITS_B -> R.string.hunter_exec_product_fits_b
            HunterDownloadProduct.NASA_TOI -> R.string.hunter_exec_product_toi
            HunterDownloadProduct.NASA_CONFIRMED -> R.string.hunter_exec_product_confirmed
            HunterDownloadProduct.EXOMAST_TCE -> R.string.hunter_exec_product_exomast
            HunterDownloadProduct.EXOFOP_CTOI -> R.string.hunter_campaign_ctoi
            null -> R.string.hunter_exec_download_generic
        }
        val product = strings.getString(resource)
        val total = data.bytesTotal?.takeIf { it > 0L }
        if (data.bytesDownloaded < 0 || (total != null && data.bytesDownloaded > total)) {
            Text("$product • N/A",modifier = Modifier.testTag("planet_hunter_inconsistent_progress"))
        } else if (total == null) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text(strings.getString(R.string.hunter_exec_download_unknown, product, data.bytesDownloaded),
                modifier = Modifier.testTag("planet_hunter_download_progress"))
        } else {
            val progress = (data.bytesDownloaded.toDouble() / total).toFloat().coerceIn(0f, 1f)
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Text(strings.getString(R.string.hunter_exec_download_known, product, data.bytesDownloaded, total),
                modifier = Modifier.testTag("planet_hunter_download_progress"))
        }
    }
    data.httpCode?.let { Text(strings.getString(R.string.hunter_exec_http, it)) }
    data.errorCode?.let {
        val localizedError = when (it.name) {
            "NETWORK" -> R.string.hunter_exec_error_network
            "TIMEOUT" -> R.string.hunter_exec_error_timeout
            "HTTP" -> R.string.hunter_exec_error_http
            "EMPTY_BODY" -> R.string.hunter_exec_error_empty_body
            "UNAUTHORIZED_REDIRECT" -> R.string.hunter_exec_error_redirect
            "TOO_MANY_REDIRECTS" -> R.string.hunter_exec_error_redirect_limit
            "PRODUCT_TOO_LARGE" -> R.string.hunter_exec_error_product_size
            "INVALID_DATA" -> R.string.hunter_exec_error_invalid_data
            "STORAGE_LOW" -> R.string.hunter_exec_wait_storage
            "MEMORY_LOW" -> R.string.hunter_exec_error_memory
            "FOREGROUND_START_DENIED" -> R.string.hunter_exec_error_foreground_denied
            "FOREGROUND_TIMEOUT" -> R.string.hunter_exec_error_foreground_timeout
            "WORK_INTERRUPTED" -> R.string.hunter_exec_error_work_interrupted
            "SOURCE_CHANGED" -> R.string.hunter_exec_error_source_changed
            "INTERNAL" -> R.string.hunter_exec_error_internal
            else -> null
        }
        if (localizedError != null) Text(strings.getString(localizedError))
        Text(strings.getString(R.string.hunter_exec_detail, it.name),
            modifier = Modifier.testTag("planet_hunter_execution_error"))
    }
    data.transportDiagnostic?.let { Text(strings.getString(R.string.hunter_exec_transport_cause, it),
        modifier = Modifier.testTag("planet_hunter_transport_cause")) }
    if (data.updatedAtMillis > 0L) {
        val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM,
            strings.resources.configuration.locales[0]).format(Date(data.updatedAtMillis))
        Text(strings.getString(R.string.hunter_exec_updated, time), style = MaterialTheme.typography.bodySmall)
    }
}
