package com.synthesis

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.synthesis.ui.i18n.AppLanguage
import com.synthesis.ui.i18n.AppLanguageManager
import com.synthesis.ui.i18n.trNow
import com.synthesis.ui.screens.ScientificDepartment
import com.synthesis.domain.model.terra.TerraDomain
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReleaseRouteAndOfflineTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun homeSearchRemainsAfterActivityRecreationAndCanBeReset() {
        selectHomeDepartment(ScientificDepartment.ALL)
        homeList().performScrollToKey("home_department_selector")
        ui.onNodeWithTag("home_module_search").performTextReplacement("no-such-module-842169")
        homeList().performScrollToKey("home_modules_empty")
        ui.onNodeWithTag("home_module_search_reset").assertIsDisplayed()

        ui.activityRule.scenario.recreate()
        homeList().performScrollToKey("home_department_selector")
        ui.onNodeWithTag("home_module_search").assertTextContains("no-such-module-842169")
        homeList().performScrollToKey("home_modules_empty")
        ui.onNodeWithTag("home_module_search_reset").performClick()
        homeList().performScrollToKey("catalog_item_xilon_ai")
        ui.onNodeWithTag("catalog_item_xilon_ai").assertIsDisplayed()
    }

    @Test fun advancedMenuAndTabsUseTheSameCatalogIncludingTechnosignatures() {
        selectHomeDepartment(ScientificDepartment.COSMOLOGY)
        homeList().performScrollToKey("catalog_item_black_holes")
        ui.onNodeWithTag("catalog_item_black_holes").assertIsDisplayed().performClick()
        val catalogLabel = trNow("MENIU TOATE MODULELE (22)")
        ui.onNodeWithTag("advanced_modules_open")
            .assertIsDisplayed()
            .assertHasClickAction()
            .assert(hasText(catalogLabel) or hasContentDescription(catalogLabel))
            .performTouchInput { click() }
        ui.onNodeWithTag("advanced_modules_count", useUnmergedTree = true).assertTextContains(trNow("22 MODULE"))
        val list = ui.onNodeWithTag("advanced_modules_list", useUnmergedTree = true)
        val expected = listOf(
            "MAST_BATCH", "MAST_SYNC", "SMART_SCOPE", "FITS_SUMMARY", "TELESCOPE_VISION",
            "SKY_RADAR", "TELESCOPE_CONTROL", "LIVE_PHOTOMETRY", "AR_SKY_CAMERA",
            "EXTRATERRESTRIAL_LIFE", "JWST_SPECTROSCOPY", "PLATO_ASTEROSEISMOLOGY",
            "ROMAN_MICROLENSING", "EXOMOON_OCEANS", "SPACE_WEATHER", "BIOSIGNATURES",
            "TECHNOSIGNATURES", "FALSE_POSITIVE_RESCUE", "HARMONIC_STITCHER", "CLIMATE_SIMULATOR",
            "BIG_BANG_COSMOLOGY", "BLACK_HOLES"
        )
        expected.forEach { id ->
            list.performScrollToKey(id)
            ui.onNodeWithTag("advanced_module_$id", useUnmergedTree = true)
                .assertExists().assertHasClickAction()
        }
        list.performScrollToKey("TECHNOSIGNATURES")
        ui.onNodeWithTag("advanced_module_TECHNOSIGNATURES", useUnmergedTree = true)
            .assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
        // A trial or subscription can legitimately open the content rather than the gate.
        // Both outcomes must name the selected module; a failed/ignored tap satisfies neither.
        ui.onNodeWithTag("advanced_modules_list", useUnmergedTree = true).assertDoesNotExist()
        ui.onNode(
            hasText(trNow("PHOTOMETRIC ANOMALIES")) or hasText(trNow("Deblochează Technosignatures")),
            useUnmergedTree = true
        ).assertExists()
    }

    @Test fun technosignaturesOpensDuringTrialAndRelocksAfterExpiryWithoutClosingFreeLab() {
        // This fixture changes only the disposable emulator's local trial clock data.
        // No subscription, production switch, purchase, or account is injected.
        val manager = ui.activity.subscriptionManager
        val prefs = ui.activity.getSharedPreferences("synthesis_billing_prefs", android.content.Context.MODE_PRIVATE)
        val trialKeys = listOf("key_first_launch_time", "key_last_tick_time",
            "key_high_watermark_wall_ms", "key_accumulated_usage_ms")
        val saved = trialKeys.associateWith { key -> if (prefs.contains(key)) prefs.getLong(key, 0) else null }
        val now = System.currentTimeMillis()
        org.junit.Assert.assertFalse("Billing-free emulator required", manager.isPro.value)

        try {
            ui.runOnIdle {
                prefs.edit().putLong(trialKeys[0], now)
                    .putLong(trialKeys[1], now)
                    .putLong(trialKeys[2], now)
                    .putLong(trialKeys[3], 0L).apply()
                manager.tickUsage(nowWallMs = now)
                org.junit.Assert.assertTrue(manager.hasProAccess.value)
                org.junit.Assert.assertFalse(manager.isPro.value)
            }

            selectHomeDepartment(ScientificDepartment.COSMOLOGY)
            homeList().performScrollToKey("catalog_item_black_holes")
            ui.onNodeWithTag("catalog_item_black_holes").assertIsDisplayed().performClick()
            ui.onNodeWithTag("advanced_modules_open").assertIsDisplayed().performClick()
            ui.onNodeWithTag("advanced_modules_list", useUnmergedTree = true)
                .performScrollToKey("TECHNOSIGNATURES")
            ui.onNodeWithTag("advanced_module_TECHNOSIGNATURES", useUnmergedTree = true)
                .assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
            ui.onNode(hasText(trNow("PHOTOMETRIC ANOMALIES")), useUnmergedTree = true).assertExists()
            ui.onNodeWithTag("lock_screen_paywall").assertDoesNotExist()

            ui.runOnIdle {
                manager.tickUsage(nowWallMs = now + com.synthesis.data.billing.SubscriptionManager.TRIAL_DURATION_MS + 1_000L)
                org.junit.Assert.assertFalse(manager.hasProAccess.value)
                org.junit.Assert.assertTrue(manager.isLocked.value)
            }
            ui.onNode(hasText(trNow("PHOTOMETRIC ANOMALIES")), useUnmergedTree = true).assertDoesNotExist()
            ui.onNodeWithTag("lock_screen_paywall").assertExists()
            ui.onNode(hasText(trNow("Deblochează Technosignatures")), useUnmergedTree = true).assertExists()
            ui.onNodeWithTag("paywall_close_button").performClick()
            // The product's free Black Holes entry must still be usable after trial expiry.
            ui.onNodeWithTag("advanced_modules_open").assertIsDisplayed()
            ui.onNodeWithTag("lock_screen_paywall").assertDoesNotExist()
        } finally {
            ui.runOnIdle {
                val editor = prefs.edit()
                saved.forEach { (key, previous) ->
                    if (previous == null) editor.remove(key) else editor.putLong(key, previous)
                }
                check(editor.commit())
                manager.tickUsage()
            }
        }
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

            // Verify the actual archive and its WebView from Home without a live
            // endpoint. Bundled records must remain plot-capable, not turn into
            // a fake successful live import.
            ui.onNodeWithTag("home_nav_exoplanets").performClick()
            ui.onNodeWithTag("archive_fetch_scope")
                .assertIsDisplayed()
                .assert(hasText("${trNow("Official import this session")}: 0", substring = true))
                .assert(hasText(trNow("Verified cached import"), substring = true))
            ui.onNodeWithTag("exoplanet_dashboard").performClick()
            ui.waitUntil(timeoutMillis = 18_000) {
                ui.onAllNodesWithTag("dashboard_mixed_detail_toggle").fetchSemanticsNodes().isNotEmpty()
            }
            ui.onNodeWithTag("dashboard_mixed_detail_toggle").performClick()
            ui.waitUntil(timeoutMillis = 18_000) {
                dashboardValue(
                    """
                    (typeof TOTAL_INPUT_COUNT !== 'undefined') &&
                    TOTAL_INPUT_COUNT > 0 && TOTAL_BUNDLED > 0 &&
                    TOTAL_BUNDLED <= TOTAL_INPUT_COUNT &&
                    TOTAL_CHART_ELIGIBLE > 0 && TOTAL_CHART_ELIGIBLE <= TOTAL_INPUT_COUNT &&
                    RAW_EXOPLANETS.length <= 50 &&
                    document.body.innerText.includes(I18N.scopeNote)
                    """.trimIndent()
                ) == "true"
            }
            ui.onNodeWithTag("exoplanet_dashboard_back").performClick()
            ui.onNodeWithTag("exoplanet_back").performClick()
            ui.onNodeWithTag("top_new_investigation").assertIsDisplayed()

            // On the same disconnected device exercise the actual five Terra tabs,
            // source/coverage fallback, selectors, refresh action and scenario controls.
            selectHomeDepartment(ScientificDepartment.COSMOLOGY)
            homeList().performScrollToKey("catalog_item_terra_frontier")
            ui.onNodeWithTag("catalog_item_terra_frontier").performClick()
            terraList().performScrollToKey("terra_tab_selector")
            ui.onNodeWithTag("terra_tab_pipeline").assertIsSelected()
            val refresh = terraTarget("terra_pipeline_refresh")
            ui.waitUntil(timeoutMillis = 15_000) {
                ui.onAllNodes(hasTestTag("terra_pipeline_refresh") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
            }
            refresh.assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
            // CI downloader completion is independent of Compose idleness.
            ui.waitUntil(timeoutMillis = 45_000) {
                ui.onAllNodes(hasTestTag("terra_pipeline_refresh") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
            }
            val notLive = !hasAnyDescendant(hasText("LIVE", substring = true))
            val fallback = hasAnyDescendant(hasText("N/A", substring = true) or
                hasText("CACHE", substring = true, ignoreCase = true))
            for (tag in listOf("terra_noaa_status", "terra_usgs_status", "terra_eonet_status")) {
                terraTarget(tag).assert(notLive and fallback)
            }
            val progress = terraTarget("terra_verified_progress").fetchSemanticsNode()
                .config[SemanticsProperties.ProgressBarRangeInfo].current
            assertEquals(0.287f, progress, 0.0001f)

            chooseTerraTab("terra_tab_antarctica")
            terraTarget("terra_lake_selector")
            listOf("lake_vostok", "lake_mercer", "lake_whillans", "lake_concordia", "lake_ellsworth").forEach {
                selectTerraOption("terra_lake_$it")
            }
            terraTarget("terra_bedrock_selector")
            listOf("denman_canyon", "gamburtsev_mountains", "bentley_subglacial_trench", "wilkes_subglacial_basin").forEach {
                selectTerraOption("terra_bedrock_$it")
            }
            changeTerraSlider("terra_ice_scenario_slider", 0.43f)

            chooseTerraTab("terra_tab_myths")
            terraTarget("terra_domains")
            TerraDomain.values().forEach {
                selectTerraOption("terra_domain_${it.name}")
            }

            chooseTerraTab("terra_tab_hadal")
            terraTarget("terra_trench_controls")
            repeat(6) { index ->
                selectTerraOption("terra_trench_$index")
            }
            terraTarget("terra_marine_data").assert(hasAnyDescendant(hasText("N/A", substring = true)))

            chooseTerraTab("terra_tab_mantle")
            changeTerraSlider("terra_mantle_scenario_slider", 1.8f)
            changeTerraSlider("terra_saa_year_slider", 2010f)

            ui.onNodeWithTag("terra_back").performClick()
            ui.onNodeWithTag("top_new_investigation").assertIsDisplayed()
        } finally {
            if (dataWasEnabled) shell("svc data enable")
            if (wifiWasEnabled) shell("svc wifi enable")
        }
    }

    private fun terraList() = ui.onNodeWithTag("terra_content", useUnmergedTree = true)

    private fun terraTarget(tag: String): SemanticsNodeInteraction {
        terraList().performScrollToNode(hasTestTag(tag))
        return ui.onNodeWithTag(tag)
    }

    private fun selectTerraOption(tag: String) {
        val option = ui.onNodeWithTag(tag, useUnmergedTree = true)
        option.assertExists().assertHasClickAction()
        // Exercise the real chooser callback exposed to accessibility services.
        // Clip/viewport positioning is not a pointer claim for these nested rows.
        option.performSemanticsAction(SemanticsActions.OnClick)
        option.assertIsSelected()
    }

    private fun chooseTerraTab(tag: String) {
        terraList().performScrollToKey("terra_tab_selector")
        ui.onNodeWithTag(tag).assertIsDisplayed().performClick().assertIsSelected()
    }

    private fun changeTerraSlider(tag: String, value: Float) {
        val slider = terraTarget(tag)
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
        val result = slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        assertEquals(value, result, 0.12f)
    }

    private fun homeList() = ui.onNodeWithTag("home_content", useUnmergedTree = true)

    private fun selectHomeDepartment(department: ScientificDepartment) {
        // Move the entire selector near the viewport start, clear of the
        // floating new-project button, before scrolling the horizontal chip row.
        homeList().performScrollToKey("home_department_selector")
        val row = ui.onNodeWithTag("home_departments", useUnmergedTree = true)
        row.performScrollToIndex(department.ordinal)
        val chip = ui.onNodeWithTag("home_department_${department.name}", useUnmergedTree = true)
        chip.performScrollTo().assertIsDisplayed().assertIsNotSelected().performClick()
        chip.assertIsSelected()
    }

    private fun findWebView(view: View): WebView? {
        if (view is WebView) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findWebView(view.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    private fun dashboardValue(expression: String): String? {
        val value = AtomicReference<String?>(null)
        val returned = CountDownLatch(1)
        ui.activityRule.scenario.onActivity { activity ->
            val webView = findWebView(activity.window.decorView)
            if (webView == null) returned.countDown()
            else webView.evaluateJavascript(expression) { result ->
                value.set(result)
                returned.countDown()
            }
        }
        return if (returned.await(1, TimeUnit.SECONDS)) value.get() else null
    }

    private fun shell(command: String): String {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        return ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command))
            .bufferedReader().use { it.readText() }
    }
}
