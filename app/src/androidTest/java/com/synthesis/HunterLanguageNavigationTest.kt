package com.synthesis

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.synthesis.service.worker.AutonomousPlanetHunterSettings as Settings
import com.synthesis.service.worker.HunterStatus
import com.synthesis.ui.i18n.AppLanguageManager
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HunterLanguageNavigationTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun campaignSelectionPersistsWithoutStartingNetworkWork() {
        val prefs = Settings.prefs(ui.activity)
        val before = Settings.selectedCampaign(prefs)
        check(Settings.activeSession(prefs) == null)
        try {
            ui.onNodeWithTag("home_content").performScrollToNode(hasTestTag("catalog_item_xilon_ai"))
            ui.onNodeWithTag("catalog_item_xilon_ai").assertIsDisplayed().performTouchInput { click() }
            ui.onNodeWithTag("xilon_content").performScrollToNode(hasTestTag("planet_hunter_card"))
            val campaign = com.synthesis.service.worker.HunterDiscoveryCampaign.SINGLE_DIP_REVIEW
            ui.onNodeWithTag("planet_hunter_campaign_" + campaign.name)
                .performScrollTo().assertIsDisplayed().performTouchInput { click() }
            ui.waitUntil(5_000) { Settings.selectedCampaign(prefs) == campaign }
            check(Settings.activeSession(prefs) == null)
        } finally {
            Settings.selectCampaign(ui.activity,before)
        }
    }

    @Test fun storedRomanianReceiptRendersInEachSelectedLanguageWithoutRunningBatch() {
        val prefs = Settings.prefs(ui.activity)
        val oldStatus = prefs.getString(Settings.STATUS, null)
        val oldReceipt = prefs.getString(Settings.INDEX, null)
        val initialLanguage = AppLanguageManager.selectedLanguage.value
        val expected = listOf(
            "it" to "Indice MAST · coppia di settori: 97 → 98",
            "de" to "MAST-Index · Sektorpaar: 97 → 98",
            "en" to "MAST index · sector pair: 97 → 98",
            "ro" to "Index MAST · pereche de sectoare: 97 → 98",
        )
        check(prefs.edit().putString(Settings.STATUS, "INDEX MAST • sectoarele 97, 98").commit())
        try {
            for ((code, translated) in expected) {
                ui.onNodeWithTag("top_language_button").assertIsDisplayed().performTouchInput { click() }
                ui.onNodeWithTag("language_option_$code").performScrollTo().assertIsDisplayed().performTouchInput { click() }
                ui.waitUntil(8_000) { AppLanguageManager.getCurrentEffectiveLanguage().code == code }
                ui.onNodeWithTag("home_content").performScrollToNode(hasTestTag("catalog_item_xilon_ai"))
                ui.onNodeWithTag("catalog_item_xilon_ai").assertIsDisplayed().performTouchInput { click() }
                ui.onNodeWithTag("xilon_content").performScrollToNode(hasTestTag("planet_hunter_card"))
                ui.waitUntil(8_000) {
                    runCatching { ui.onNodeWithTag("planet_hunter_status", useUnmergedTree = true)
                        .assertTextEquals(translated) }.isSuccess
                }
                ui.onNodeWithTag("planet_hunter_status", useUnmergedTree = true).assertTextEquals(translated)
                if (code == "it") {
                    val status = HunterStatus.of(HunterStatus.Kind.ANALYZING, 25155310)
                    check(prefs.edit().putString(Settings.STATUS, status.encode()).commit())
                    ui.waitUntil(8_000) {
                        runCatching {
                            ui.onNodeWithTag("planet_hunter_status", useUnmergedTree = true)
                                .assertTextEquals("Analisi FITS · TIC 25155310")
                        }.isSuccess
                    }
                    check(prefs.edit().putString(Settings.STATUS, "INDEX MAST • sectoarele 97, 98").commit())
                }
                val reasons = listOf(
                    "BUDGET" to com.synthesis.R.string.hunter_grid_pending,
                    "UNREPRESENTABLE_GRID" to com.synthesis.R.string.hunter_grid_blocked,
                )
                for ((reason, label) in reasons) {
                    // Test-only receipt; no catalogue, worker, candidate or probability is fabricated.
                    val grid = org.json.JSONObject()
                        .put("reason", reason)
                        .put("requestedGridPoints", 80)
                        .put("completedGridPoints", 20)
                        .put("minimumDays", 1.0)
                        .put("maximumDays", 8.0)
                    val receipt = org.json.JSONObject()
                        .put("pair", Settings.selected(prefs).name)
                        .put("gridStop", grid)
                    check(prefs.edit().putString(Settings.INDEX, receipt.toString())
                        .putString(Settings.STATUS, HunterStatus.of(HunterStatus.Kind.RESIDUAL_WORK_LIMIT).encode())
                        .commit())
                    val copy = com.synthesis.ui.i18n.localizedAppContext(ui.activity)
                        .getString(label, 20, 80, "1", "8")
                    ui.waitUntil(8_000) {
                        runCatching { ui.onNodeWithTag("planet_hunter_grid_progress", useUnmergedTree = true)
                            .assertTextEquals(copy) }.isSuccess
                    }
                    ui.onNodeWithTag("planet_hunter_grid_progress", useUnmergedTree = true)
                        .performScrollTo().assertIsDisplayed()
                }
                check(prefs.edit().putString(Settings.STATUS, "INDEX MAST • sectoarele 97, 98").commit())
                ui.onNodeWithTag("xilon_back_button").assertIsDisplayed().performTouchInput { click() }
            }
        } finally {
            prefs.edit().putString(Settings.STATUS, oldStatus).putString(Settings.INDEX, oldReceipt).commit()
            ui.runOnUiThread { AppLanguageManager.setLanguage(ui.activity, initialLanguage) }
        }
    }
}
