package com.synthesis

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.synthesis.service.worker.AutonomousPlanetHunterSettings as Settings
import com.synthesis.service.worker.HunterDownloadProduct
import com.synthesis.service.worker.HunterTransportAcceptance
import java.util.concurrent.atomic.AtomicLong
import com.synthesis.service.worker.HunterRunPhase
import com.synthesis.service.worker.HunterRunSource
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs in the dedicated network-enabled Android acceptance workflow. No local FITS
 * fixture, substituted gateway, synthesized candidate, or fake ViewModel is used.
 */
@RunWith(AndroidJUnit4::class)
class HunterRealFitsManualTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test
    fun manualTapStartsAndVerifiesARealSPOCFitsBeforeStop() {
        assumeTrue(
            "Real MAST acceptance is invoked explicitly by the dedicated Android workflow",
            InstrumentationRegistry.getArguments().getString("hunterLive") == "true",
        )
        val restartStage = InstrumentationRegistry.getArguments().getString("hunterRestartStage")
        if (restartStage == "resume") {
            verifyProcessRestart()
            return
        }
        val prefs = Settings.prefs(ui.activity)
        val previousPeriodic = prefs.getBoolean(Settings.ENABLED, false)
        ui.onNodeWithTag("home_content").performScrollToNode(hasTestTag("catalog_item_xilon_ai"))
        ui.onNodeWithTag("catalog_item_xilon_ai").assertIsDisplayed().performTouchInput { click() }
        ui.onNodeWithTag("xilon_content").performScrollToNode(hasTestTag("planet_hunter_card"))
        val forceDrop = InstrumentationRegistry.getArguments().getString("hunterDropIndexA") == "true"
        val interruptedOffset = AtomicLong(0)
        if (forceDrop) {
            // The test uses the real STScI socket. Close it once mid-body, not via a mocked
            // error/response. End-to-end evidence must still come from the original session.
            java.io.File(ui.activity.noBackupFilesDir, "hunter-index-v1").deleteRecursively()
            java.io.File(ui.activity.noBackupFilesDir, "hunter-partial-v1").deleteRecursively()
            HunterTransportAcceptance.afterChunk = { product, call, bytes, total ->
                if (product == HunterDownloadProduct.INDEX_A && total != null &&
                    bytes in 1_475_981L until total && interruptedOffset.compareAndSet(0, bytes)) {
                    call.cancel()
                    Log.i("HunterRealFitsAcceptance", "LIVE_INDEX_CONNECTION_CUT offset=$bytes total=$total")
                }
            }
        }
        val requestedAt = System.currentTimeMillis()
        val tapUptime = SystemClock.elapsedRealtime()
        var safeStopped = false
        var previousPhase = ""
        var indexCutFailure: JSONObject? = null
        var latestFailure: JSONObject? = null
        fun captureProgress(event: String, force: Boolean = false) {
            val state = Settings.snapshot(prefs)
            // Exclude the session token, preferences dump, endpoints and user data.
            val failedAttempt = prefs.getString(Settings.LAST_FAILURE, null)?.let {
                runCatching { JSONObject(it) }.getOrNull()
            }?.takeIf { it.optLong("at") >= requestedAt }
            if (failedAttempt != null) {
                latestFailure = failedAttempt
                val cut = interruptedOffset.get()
                if (indexCutFailure == null && cut > 0 &&
                    failedAttempt.optString("product") == "INDEX_A" &&
                    failedAttempt.optLong("bytesDownloaded") >= cut &&
                    !failedAttempt.isNull("exceptionTypes") &&
                    failedAttempt.optString("exceptionTypes").isNotBlank()) {
                    indexCutFailure = failedAttempt
                }
            }
            val key = "${state.source}/${state.phase}/${state.product}/${state.tic}/" +
                "${state.errorCode}/${state.httpCode}/${failedAttempt?.optLong("at")}"
            if (!force && (state.updatedAtMillis < requestedAt || key == previousPhase)) return
            previousPhase = key
            val elapsedMs = SystemClock.elapsedRealtime() - tapUptime
            Log.i("HunterRealFitsAcceptance", "HUNTER_STATE event=$event elapsedMs=$elapsedMs " +
                "source=${state.source} phase=${state.phase} product=${state.product} TIC=${state.tic} " +
                "bytes=${state.bytesDownloaded} total=${state.bytesTotal} error=${state.errorCode} " +
                "http=${state.httpCode} stopReason=${state.stopReason} " +
                "lastError=${failedAttempt?.optString("errorCode")} " +
                "lastHttp=${failedAttempt?.opt("httpCode")} " +
                "lastProduct=${failedAttempt?.opt("product")} lastTIC=${failedAttempt?.opt("tic")} " +
                "exceptionTypes=${failedAttempt?.optString("exceptionTypes")}")
        }
        try {
            ui.onNodeWithTag("planet_hunter_run").performScrollTo().assertIsDisplayed().performTouchInput { click() }
            ui.waitUntil(25_000) {
                captureProgress("manual_start")
                val s = Settings.snapshot(prefs)
                s.updatedAtMillis >= requestedAt &&
                    (s.source == HunterRunSource.MANUAL_FOREGROUND || s.source == HunterRunSource.MANUAL_WORK) &&
                    s.phase in setOf(HunterRunPhase.DOWNLOADING, HunterRunPhase.ANALYZING)
            }
            val startedAfterMs = SystemClock.elapsedRealtime() - tapUptime
            val activeToken = checkNotNull(Settings.activeSession(prefs)).token
            var evidence: JSONObject? = null
            try {
                ui.waitUntil(360_000) {
                    captureProgress("real_fits")
                    val s = Settings.snapshot(prefs)
                    if (s.updatedAtMillis >= requestedAt && s.phase == HunterRunPhase.FAILED) {
                        throw AssertionError("Live Hunter failed: ${s.errorCode}, HTTP ${s.httpCode}, product ${s.product}")
                    }
                    evidence = prefs.getString(Settings.LAST_VERIFIED_FITS, null)?.let {
                        runCatching { JSONObject(it) }.getOrNull()
                    }?.takeIf {
                        it.optLong("verifiedAt") >= requestedAt &&
                            it.optString("sessionToken") == activeToken &&
                            it.optString("source") in setOf("MANUAL_FOREGROUND", "MANUAL_WORK")
                    }
                    evidence != null
                }
            } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
                captureProgress("real_fits_timeout", force = true)
                val s = Settings.snapshot(prefs)
                throw AssertionError("No current-session FITS receipt after 360 s: phase=${s.phase}, " +
                    "product=${s.product}, bytes=${s.bytesDownloaded}, error=${s.errorCode}, " +
                    "exceptionTypes=${latestFailure?.optString("exceptionTypes")}", e)
            }
            val data = checkNotNull(evidence)
            if (forceDrop) {
                val cut = interruptedOffset.get()
                assertTrue("The real transfer was never interrupted mid-index", cut >= 1_475_981)
                captureProgress("download_recovered", force = true)
                val failure = checkNotNull(indexCutFailure) { "No recorded exception for the interrupted index prefix" }
                assertEquals("INDEX_A", failure.getString("product"))
                assertTrue("No fresh transport exception", failure.getLong("at") >= requestedAt)
                assertFalse("No exact exception type", failure.optString("exceptionTypes").isBlank())
                assertTrue("Partial transfer progress was lost", failure.getLong("bytesDownloaded") >= cut)
                Log.i("HunterRealFitsAcceptance", "LIVE_INDEX_AUTOMATIC_RECOVERY cut=$cut type=${failure.getString("exceptionTypes")} sameSession=true")
            }
            val tic = data.getLong("tic")
            val sector = data.getInt("sector")
            val file = data.getString("filename")
            val hash = data.getString("sha256")
            val source = data.getString("source")
            val bytes = data.getLong("downloadBytes")
            val raw = data.getInt("rawCadences")
            val retained = data.getInt("retainedCadences")
            assertTrue(tic > 0)
            assertTrue("Unexpected FITS sector: $sector", sector in setOf(1, 2, 64, 69, 97, 98))
            assertTrue(file.matches(Regex("tess[0-9]{13}-s[0-9]{4}-[0-9]{16}-[0-9]{4}-s_lc\\.fits")))
            assertTrue(file.contains("-s%04d-%016d-".format(java.util.Locale.US, sector, tic)))
            assertTrue(hash.matches(Regex("[0-9a-f]{64}")))
            assertTrue(bytes in 1L..(18L * 1024L * 1024L))
            assertTrue(raw in 1200..50_000)
            assertTrue(retained in 200..3800)
            Log.i("HunterRealFitsAcceptance",
                "REAL_FITS_VERIFIED source=$source startMs=$startedAfterMs TIC=$tic sector=$sector bytes=$bytes raw=$raw retained=$retained sha256=$hash file=$file")

            if (restartStage == "prepare") {
                var cursor = 0L
                var digest = ""
                ui.waitUntil(420_000) {
                    val summary = prefs.getString(Settings.INDEX, null)?.let { JSONObject(it) }
                    cursor = summary?.optLong("lastTic") ?: 0L
                    digest = summary?.optString("archivesSha").orEmpty()
                    cursor >= tic && digest.matches(Regex("([0-9a-f]{64}:){2}[0-9a-f]{64}"))
                }
                check(Settings.activeSession(prefs)?.token == activeToken)
                restartFile().writeText(JSONObject().put("token", activeToken).put("cursor", cursor)
                    .put("digest", digest).put("count", prefs.getLong(Settings.PROCESSED, 0))
                    .put("previousPeriodic", previousPeriodic).put("pid", android.os.Process.myPid()).toString())
                safeStopped = true // The external harness deliberately force-stops the process.
                Log.i("HunterRealFitsAcceptance", "HUNTER_PROCESS_PREPARED cursor=$cursor")
                return
            }

            ui.onNodeWithTag("planet_hunter_stop").performScrollTo().assertIsDisplayed().performTouchInput { click() }
            ui.waitUntil(15_000) { Settings.snapshot(prefs).phase == HunterRunPhase.STOPPED }
            safeStopped = true
            assertEquals(previousPeriodic, prefs.getBoolean(Settings.ENABLED, false))
            val retainedEvidence = JSONObject(checkNotNull(prefs.getString(Settings.LAST_VERIFIED_FITS, null)))
            assertTrue(retainedEvidence.optLong("verifiedAt") >= data.getLong("verifiedAt"))
            assertTrue(retainedEvidence.getString("sha256").matches(Regex("[0-9a-f]{64}")))
            Log.i("HunterRealFitsAcceptance", "MANUAL_STOP_CONFIRMED periodicSettingUnchanged=$previousPeriodic")
        } finally {
            HunterTransportAcceptance.afterChunk = null
            if (!safeStopped) {
                captureProgress("failure_before_cleanup", force = true)
                ui.runOnUiThread { Settings.stopOnce(ui.activity) }
            }
        }
    }

    private fun restartFile() = java.io.File(ui.activity.noBackupFilesDir, "hunter-restart-test.json")

    private fun verifyProcessRestart() {
        val marker = JSONObject(restartFile().readText())
        val prefs = Settings.prefs(ui.activity)
        val token = marker.getString("token")
        val cursor = marker.getLong("cursor")
        val count = marker.getLong("count")
        assertNotEquals("Expected a different application process", marker.getInt("pid"), android.os.Process.myPid())
        assertEquals(token, Settings.activeSession(prefs)?.token)
        assertTrue(prefs.getLong(Settings.PROCESSED, 0) >= count)
        val persisted = JSONObject(checkNotNull(prefs.getString(Settings.INDEX, null)))
        assertEquals(marker.getString("digest"), persisted.getString("archivesSha"))
        val restartCursor = persisted.getLong("lastTic")
        val restartCount = prefs.getLong(Settings.PROCESSED, 0)
        assertTrue(restartCursor >= cursor)
        val resumedAt = System.currentTimeMillis()
        try {
            ui.onNodeWithTag("home_content").performScrollToNode(hasTestTag("catalog_item_xilon_ai"))
            ui.onNodeWithTag("catalog_item_xilon_ai").assertIsDisplayed().performTouchInput { click() }
            ui.onNodeWithTag("xilon_content").performScrollToNode(hasTestTag("planet_hunter_card"))
            val run = ui.onNodeWithTag("planet_hunter_run").performScrollTo()
            run.assertIsDisplayed().performTouchInput { click() }
            ui.waitUntil(420_000) {
                val summary = prefs.getString(Settings.INDEX, null)?.let { JSONObject(it) }
                val fits = prefs.getString(Settings.LAST_VERIFIED_FITS, null)?.let { JSONObject(it) }
                val state = Settings.snapshot(prefs)
                if (state.phase == HunterRunPhase.FAILED)
                    throw AssertionError("Restart failed at ${state.product}: ${state.errorCode}, HTTP ${state.httpCode}")
                summary != null && fits != null &&
                    summary.optString("archivesSha") == marker.getString("digest") &&
                    summary.optLong("lastTic") > restartCursor && prefs.getLong(Settings.PROCESSED, 0) > restartCount &&
                    fits.optLong("verifiedAt") >= resumedAt && fits.optLong("tic") > restartCursor &&
                    fits.optString("sessionToken") == token && fits.optLong("downloadBytes") > 0 &&
                    fits.optString("sha256").matches(Regex("[0-9a-f]{64}"))
            }
            ui.onNodeWithTag("planet_hunter_stop").performScrollTo().assertIsDisplayed().performTouchInput { click() }
            ui.waitUntil(15_000) { Settings.snapshot(prefs).phase == HunterRunPhase.STOPPED }
            assertEquals(marker.getBoolean("previousPeriodic"), prefs.getBoolean(Settings.ENABLED, false))
            assertNull(Settings.activeSession(prefs))
            Log.i("HunterRealFitsAcceptance", "HUNTER_PROCESS_RESUMED sameSession=true previousCursor=$restartCursor")
        } finally {
            restartFile().delete()
            ui.runOnUiThread { Settings.stopOnce(ui.activity) }
        }
    }
}
