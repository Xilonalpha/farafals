package com.synthesis

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.synthesis.ui.i18n.AppLanguage
import com.synthesis.ui.i18n.AppLanguageManager
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReleaseRouteAndOfflineTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun homeSearchRemainsAfterActivityRecreationAndCanBeReset() {
        ui.onNodeWithTag("home_content").performScrollToNode(hasTestTag("home_departments"))
        ui.onNodeWithTag("home_departments").performScrollToNode(hasTestTag("home_department_ALL"))
        ui.onNodeWithTag("home_department_ALL").performClick()
        ui.onNodeWithTag("home_content").performScrollToNode(hasTestTag("home_module_search"))
        ui.onNodeWithTag("home_module_search").performTextReplacement("no-such-module-842169")
        ui.onNodeWithTag("home_content").performScrollToNode(hasTestTag("home_module_search_reset"))
        ui.onNodeWithTag("home_module_search_reset").assertIsDisplayed()

        ui.activityRule.scenario.recreate()
        ui.onNodeWithTag("home_content").performScrollToNode(hasTestTag("home_module_search"))
        ui.onNodeWithTag("home_module_search").assertTextContains("no-such-module-842169")
        ui.onNodeWithTag("home_content").performScrollToNode(hasTestTag("home_module_search_reset"))
        ui.onNodeWithTag("home_module_search_reset").performClick()
        ui.onNodeWithTag("home_content").performScrollToNode(hasTestTag("catalog_item_xilon_ai"))
        ui.onNodeWithTag("catalog_item_xilon_ai").assertIsDisplayed()
    }

    @Test fun languageChoiceRecreatesActivityAndPersistsAcrossAnotherRecreation() {
        val original = AppLanguageManager.selectedLanguage.value
        val target = if (original == AppLanguage.ITALIAN) AppLanguage.GERMAN else AppLanguage.ITALIAN
        try {
            ui.onNodeWithTag("top_language_button").performClick()
            ui.onNodeWithTag("language_option_${target.code}").performScrollTo().performClick()
            ui.onNodeWithTag("top_language_button").assertIsDisplayed()
            assertEquals(target, AppLanguageManager.selectedLanguage.value)
            ui.activityRule.scenario.recreate()
            ui.onNodeWithTag("top_language_button").assertIsDisplayed()
            assertEquals(target, AppLanguageManager.getCurrentEffectiveLanguage())
        } finally {
            ui.activityRule.scenario.onActivity { activity -> AppLanguageManager.setLanguage(activity, original) }
            ui.activityRule.scenario.recreate()
        }
    }

    @Test fun archiveDashboardBackStackReturnsToActualHome() {
        ui.onNodeWithTag("home_nav_exoplanets").performClick()
        ui.onNodeWithTag("refresh_archive_button").assertIsDisplayed()
        ui.onNodeWithTag("exoplanet_dashboard").performClick()
        ui.onNodeWithTag("exoplanet_dashboard_back").assertIsDisplayed().performClick()
        ui.onNodeWithTag("refresh_archive_button").assertIsDisplayed()
        ui.onNodeWithTag("exoplanet_back").performClick()
        ui.onNodeWithTag("top_new_investigation").assertIsDisplayed()
    }

    @Test fun localResearchFiltersAndResetOperateWithoutAnInternetTransport() {
        // Never change radios on a physical phone running a developer test.
        assumeTrue(Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"))
        val manager = requireNotNull(
            InstrumentationRegistry.getInstrumentation().targetContext
                .getSystemService(ConnectivityManager::class.java)
        )
        val wifi = shell("settings get global wifi_on").trim()
        val data = shell("settings get global mobile_data").trim()
        val current = manager.getNetworkCapabilities(manager.activeNetwork)
        val wifiWasEnabled = (wifi.toIntOrNull() ?: 0) > 0 ||
            current?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val dataWasEnabled = data == "1" ||
            current?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        try {
            shell("svc wifi disable")
            shell("svc data disable")
            ui.waitUntil(timeoutMillis = 15_000) {
                val active = manager.getNetworkCapabilities(manager.activeNetwork)
                active == null || !active.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }
            ui.onNodeWithTag("home_nav_research").performClick()
            ui.onNodeWithTag("research_favorites").assertIsNotSelected().performClick()
            ui.onNodeWithTag("research_favorites").assertIsSelected()
            ui.onNodeWithTag("search_field").performTextReplacement("unmatched-research-842169")
            ui.waitUntil(timeoutMillis = 10_000) {
                ui.onAllNodesWithTag("research_reset_filters").fetchSemanticsNodes().isNotEmpty()
            }
            ui.onNodeWithTag("research_reset_filters").assertIsDisplayed().performClick()
            ui.onNodeWithTag("research_favorites").assertIsNotSelected()
            ui.onNodeWithTag("back_button").performClick()
            ui.onNodeWithTag("top_new_investigation").assertIsDisplayed()

            // Terra starts model rendering and schedules live refresh in its
            // ViewModel. Keep the emulator disconnected and do not tap refresh.
            ui.onNodeWithTag("home_content").performScrollToNode(hasTestTag("home_departments"))
            ui.onNodeWithTag("home_departments").performScrollToNode(hasTestTag("home_department_COSMOLOGY"))
            ui.onNodeWithTag("home_department_COSMOLOGY").performClick()
            ui.onNodeWithTag("home_content").performScrollToNode(hasTestTag("catalog_item_terra_frontier"))
            ui.onNodeWithTag("catalog_item_terra_frontier").performClick()
            ui.onNodeWithTag("terra_content").performScrollToNode(hasTestTag("terra_tab_pipeline"))
            ui.onNodeWithTag("terra_tab_pipeline").assertIsSelected()
            ui.onNodeWithTag("terra_tab_antarctica").performClick().assertIsSelected()
            ui.onNodeWithTag("terra_back").performClick()
            ui.onNodeWithTag("top_new_investigation").assertIsDisplayed()
        } finally {
            if (dataWasEnabled) shell("svc data enable")
            if (wifiWasEnabled) shell("svc wifi enable")
        }
    }

    private fun shell(command: String): String {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        return ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command))
            .bufferedReader().use { it.readText() }
    }
}
