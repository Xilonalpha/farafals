package com.synthesis

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Real Compose controls in MainActivity, not a separately mounted preview. */
@RunWith(AndroidJUnit4::class)
class ReleaseNavigationTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun romanArchiveEntryShowsNoVerifiedScienceAndDoesNotQueryAutomatically() {
        val home = ui.onNodeWithTag("home_content", useUnmergedTree = true)
        home.performScrollToKey("catalog_item_xilon_ai")
        ui.onNodeWithTag("catalog_item_xilon_ai").assertIsDisplayed().performTouchInput { click() }
        val xilon = ui.onNodeWithTag("xilon_content", useUnmergedTree = true)
        xilon.performScrollToKey("official_roman_discovery")
        ui.onNodeWithTag("xilon_roman_open").assertIsDisplayed().performTouchInput { click() }
        ui.onNodeWithTag("xilon_roman_dialog").assertExists()
        ui.onNodeWithTag("xilon_roman_analysis_unavailable", useUnmergedTree = true).assertExists()
        ui.onNodeWithTag("xilon_roman_fetch").assertIsDisplayed()
        ui.onNodeWithTag("xilon_roman_catalog_page", useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithTag("xilon_roman_export_csv").assertDoesNotExist()
        ui.onNodeWithTag("xilon_roman_asdf_ready", useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithTag("xilon_roman_cgi_preview", useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithTag("xilon_roman_close").assertIsDisplayed().performTouchInput { click() }
        ui.onNodeWithTag("xilon_roman_dialog").assertDoesNotExist()
        xilon.performScrollToNode(hasTestTag("xilon_tic_input"))
        ui.onNodeWithTag("xilon_tic_input").assertExists()
    }


    @Test fun officialSpocArchiveEntryRejectsAnUnspecifiedEventBeforeNetwork() {
        ui.onNodeWithTag("home_content").performScrollToNode(hasTestTag("catalog_item_xilon_ai"))
        ui.onNodeWithTag("catalog_item_xilon_ai").performClick()
        ui.onNodeWithTag("xilon_content").performScrollToNode(hasTestTag("spoc_dv_open"))
        ui.onNodeWithTag("spoc_dv_open").assertIsDisplayed().performTouchInput { click() }
        ui.onNodeWithTag("spoc_dv_dialog").assertExists()
        ui.onNodeWithTag("spoc_dv_fetch").assertIsDisplayed().performTouchInput { click() }
        ui.onNodeWithTag("spoc_dv_status", useUnmergedTree = true).assertExists()
        ui.onNodeWithTag("spoc_dv_probability", useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithTag("spoc_dv_save", useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithTag("spoc_dv_close").performClick()
        ui.onNodeWithTag("spoc_dv_dialog").assertDoesNotExist()
        ui.onNodeWithTag("xilon_content").performScrollToNode(hasTestTag("xilon_tic_input"))
        ui.onNodeWithTag("xilon_tic_input").assertExists()
    }

    @Test fun officialNeoMonitorOpensWithoutAutomaticRefresh() {
        val home = ui.onNodeWithTag("home_content", useUnmergedTree = true)
        home.performScrollToKey("home_department_selector")
        ui.onNodeWithTag("home_departments", useUnmergedTree = true)
            .performScrollToNode(hasTestTag("home_department_COSMOLOGY"))
        val cosmology = ui.onNodeWithTag("home_department_COSMOLOGY", useUnmergedTree = true)
        cosmology.assertIsDisplayed().performTouchInput { click() }
        cosmology.assertIsSelected()
        home.performScrollToKey("catalog_item_terra_frontier")
        ui.onNodeWithTag("catalog_item_terra_frontier").assertIsDisplayed().performTouchInput { click() }
        ui.onNodeWithTag("terra_content").performScrollToNode(hasTestTag("official_neo_open"))
        ui.onNodeWithTag("official_neo_open").assertIsDisplayed().performTouchInput { click() }
        ui.onNodeWithTag("official_neo_dialog").assertExists()
        ui.onNodeWithTag("official_neo_refresh").assertIsDisplayed()
        ui.onNodeWithTag("official_neo_unavailable", useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithTag("official_neo_close").performClick()
        ui.onNodeWithTag("official_neo_dialog").assertDoesNotExist()
        ui.onNodeWithTag("terra_content").performScrollToNode(hasTestTag("gwosc_open"))
        ui.onNodeWithTag("gwosc_open").performClick()
        ui.onNodeWithTag("gwosc_dialog").assertExists()
        ui.onNodeWithTag("gwosc_close").performClick()
        ui.onNodeWithTag("gwosc_dialog").assertDoesNotExist()
    }

    @Test fun planetHunterIsAccessibleWithoutRunningANetworkSearch() {
        ui.onNodeWithTag("home_content").performScrollToNode(hasTestTag("catalog_item_xilon_ai"))
        ui.onNodeWithTag("catalog_item_xilon_ai").performClick()
        ui.onNodeWithTag("xilon_content").performScrollToNode(hasTestTag("planet_hunter_card"))
        ui.onNodeWithTag("planet_hunter_periodic").assertExists()
        ui.onNodeWithTag("planet_hunter_run").assertExists()
        ui.onNodeWithTag("planet_hunter_status").assertExists()
    }

    @Test fun dismissSettingsAndLanguageDialogs() {
        ui.onNodeWithTag("top_language_button").assertIsDisplayed().performTouchInput { click() }
        ui.onNodeWithTag("language_option_en").assertIsDisplayed()
        ui.onNodeWithTag("language_dialog_close").assertIsDisplayed().performTouchInput { click() }
        ui.onNodeWithTag("language_dialog_close").assertDoesNotExist()
        ui.onNodeWithTag("top_api_keys_settings_button").performClick()
        ui.onNodeWithTag("settings_cancel_keys_button").assertIsDisplayed().performTouchInput { click() }
        ui.onNodeWithTag("settings_save_keys_button").assertDoesNotExist()
        ui.onNodeWithTag("top_new_investigation").assertIsDisplayed()
    }

    @Test fun investigationFormGuardsBlankInput() {
        ui.onNodeWithTag("top_new_investigation").performClick()
        val submit = ui.onNodeWithTag("investigation_submit")
        submit.assertIsNotEnabled()
        ui.onNodeWithTag("investigation_title").performTextReplacement("Android UI check")
        submit.assertIsNotEnabled()
        ui.onNodeWithTag("investigation_query").performTextReplacement("Inspect a transit residual")
        submit.assertIsEnabled()
        ui.onNodeWithTag("investigation_query").performTextReplacement("   ")
        submit.assertIsNotEnabled()
        ui.onNodeWithTag("new_investigation_back").performClick()
        ui.onNodeWithTag("top_new_investigation").assertIsDisplayed()
    }

    @Test fun invalidXilonTargetShowsVisibleErrorAndBackReturnsHome() {
        ui.onNodeWithTag("home_content").performScrollToNode(hasTestTag("catalog_item_xilon_ai"))
        ui.onNodeWithTag("catalog_item_xilon_ai").performClick()
        ui.onNodeWithTag("xilon_content").performScrollToNode(hasTestTag("xilon_tic_input"))
        ui.onNodeWithTag("xilon_tic_input").performTextReplacement("not-a-tic")
        ui.onNodeWithTag("xilon_scan_button").performClick()
        ui.onNodeWithTag("xilon_content").performScrollToNode(hasTestTag("xilon_scan_error"))
        ui.onNodeWithTag("xilon_scan_error").assertIsDisplayed()
        val message = when (com.synthesis.ui.i18n.AppLanguageManager.getCurrentEffectiveLanguage()) {
            com.synthesis.ui.i18n.AppLanguage.ROMANIAN -> "Identificator TIC invalid"
            com.synthesis.ui.i18n.AppLanguage.ITALIAN -> "Identificatore TIC non valido"
            com.synthesis.ui.i18n.AppLanguage.GERMAN -> "Ungültige TIC-Kennung"
            else -> "Invalid TIC identifier"
        }
        ui.onNodeWithText(message).assertIsDisplayed()
        ui.onNodeWithTag("xilon_back_button").performClick()
        ui.onNodeWithTag("top_new_investigation").assertIsDisplayed()
    }
}
