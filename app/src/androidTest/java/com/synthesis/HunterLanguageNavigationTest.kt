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

    @Test fun storedRomanianReceiptRendersInEachSelectedLanguageWithoutRunningBatch() {
        val prefs = Settings.prefs(ui.activity)
        val oldStatus = prefs.getString(Settings.STATUS, null)
        val initialLanguage = AppLanguageManager.selectedLanguage.value
        val expected = listOf(
            "it" to "Indice MAST · settori 97 e 98",
            "de" to "MAST-Index · Sektoren 97 und 98",
            "en" to "MAST index · sectors 97 and 98",
            "ro" to "Index MAST · sectoarele 97 și 98",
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
                ui.onNodeWithTag("xilon_back_button").assertIsDisplayed().performTouchInput { click() }
            }
        } finally {
            prefs.edit().putString(Settings.STATUS, oldStatus).commit()
            ui.runOnUiThread { AppLanguageManager.setLanguage(ui.activity, initialLanguage) }
        }
    }
}
