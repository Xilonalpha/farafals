package com.synthesis

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.synthesis.ui.i18n.trNow
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VisualAuditCaptureTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val stage = InstrumentationRegistry.getArguments().getString("visualStage", "after")
    private val root by lazy { File(requireNotNull(ui.activity.getExternalFilesDir(null)), "visual-audit/$stage").apply { mkdirs() } }
    @Before fun visualWorkflowOnly() {
        assumeTrue("Requires explicitly configured screenshot stage", InstrumentationRegistry.getArguments().containsKey("visualStage"))
    }
    private fun tag(value: String) = ui.onNodeWithTag(value, useUnmergedTree = true)
    private fun home() = tag("home_content")
    private fun tap(value: String) { tag(value).assertIsDisplayed().performTouchInput { click() } }
    private fun capture(id: String, waitForComposeIdle: Boolean = true) {
        if (waitForComposeIdle) ui.waitForIdle()
        val image = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            File(root, "$id.png").outputStream().use {
                check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally { image.recycle() }
    }
    private fun department(id: String) {
        home().performScrollToKey("home_department_selector")
        tag("home_departments").performScrollToNode(hasTestTag("home_department_$id"))
        tap("home_department_$id")
        tag("home_department_$id").assertIsSelected()
    }
    private fun openCatalog(id: String, dept: String) {
        if (dept != "EXOPLANETS") department(dept)
        home().performScrollToKey("catalog_item_$id")
        tap("catalog_item_$id")
    }

    @Test fun physicalTapCosmologyFromRawScrollAndCheckBounds() {
        capture("home")
        home().performScrollToNode(hasTestTag("home_departments"))
        tag("home_departments").performScrollToNode(hasTestTag("home_department_COSMOLOGY"))
        val chip = tag("home_department_COSMOLOGY").fetchSemanticsNode().boundsInRoot
        val fab = tag("fab_new_investigation").fetchSemanticsNode().boundsInRoot
        val intersects = chip.overlaps(fab)
        capture("home-cosmology-before-tap")
        val physical = runCatching { tap("home_department_COSMOLOGY"); tag("home_department_COSMOLOGY").assertIsSelected() }
        capture("home-cosmology-after-tap")
        File(root, "home-hit-test.txt").writeText("stage=$stage\nchip=$chip\nfab=$fab\noverlap=$intersects\nphysicalTapSelected=${physical.isSuccess}\n")
        if (stage == "after") {
            assertFalse("FAB intersects the visible department chip", intersects)
            physical.getOrThrow()
        }
    }

    @Test fun terraAndItsNewExplorers() {
        openCatalog("terra_frontier", "COSMOLOGY")
        capture("terra-pipeline")
        val terra = tag("terra_content")
        for (tab in listOf("antarctica","myths","hadal","mantle")) {
            terra.performScrollToKey("terra_tab_selector")
            tap("terra_tab_$tab")
            capture("terra-$tab")
        }
        terra.performScrollToKey("terra_tab_selector")
        tap("terra_tab_pipeline")
        terra.performScrollToNode(hasTestTag("official_neo_open"))
        tap("official_neo_open")
        tag("official_neo_dialog").assertExists()
        capture("asteroid-defense-dialog")
        tap("official_neo_close")
        terra.performScrollToNode(hasTestTag("gwosc_open"))
        tap("gwosc_open")
        tag("gwosc_dialog").assertExists()
        capture("gravitational-wave-explorer-dialog")
        tap("gwosc_close")
    }

    @Test fun huntAndOfficialImport() {
        openCatalog("xilon_ai", "EXOPLANETS")
        capture("xilon-discovery")
        val xilon = tag("xilon_content")
        xilon.performScrollToNode(hasTestTag("planet_hunter_card"))
        tag("planet_hunter_periodic").assertExists()
        capture("autonomous-planet-hunter")
        xilon.performScrollToNode(hasTestTag("spoc_dv_open"))
        tap("spoc_dv_open")
        tag("spoc_dv_dialog").assertExists()
        capture("spoc-import-dialog")
        tap("spoc_dv_close")
    }

    @Test fun applicationDialogsAndForms() {
        tap("top_language_button")
        capture("language-dialog")
        tap("language_dialog_close")
        tap("top_api_keys_settings_button")
        capture("api-keys-settings-dialog")
        tap("settings_cancel_keys_button")
        tap("top_new_investigation")
        tag("investigation_title").assertExists()
        capture("new-investigation-form")
    }

    @Test fun supportedLanguagePickerAndHome() {
        for (locale in listOf("ro","it","de","en","system")) {
            tap("top_language_button")
            tag("language_option_$locale").performScrollTo()
            tap("language_option_$locale")
            tag("top_language_button").assertIsDisplayed()
            capture("home-locale-$locale")
            tap("top_language_button")
            capture("language-dialog-$locale")
            tag("language_dialog_close").assertIsDisplayed()
            tap("language_dialog_close")
        }
    }

    @Test fun archives() {
        tap("home_nav_exoplanets")
        tag("archive_fetch_scope").assertExists()
        capture("exoplanet-archive")
        tap("exoplanet_dashboard")
        tag("exoplanet_dashboard_back").assertExists()
        capture("exoplanet-dashboard")
        tap("exoplanet_dashboard_back")
        tap("exoplanet_back")
        tap("home_nav_research")
        tag("research_favorites").assertExists()
        capture("research-archive")
    }

    @Test fun advancedMenuAndJwstEntry() {
        openCatalog("jwst_spectroscopy", "LABORATORY")
        tag("advanced_modules_open").assertExists()
        capture("jwst-spectroscopy-entry")
        tap("advanced_modules_open")
        tag("advanced_modules_list").assertExists()
        capture("advanced-discovery-modules")
    }

    private fun logDeepHuntMemory(step: String) {
        val runtime = Runtime.getRuntime()
        val values = android.os.Debug.MemoryInfo().also { android.os.Debug.getMemoryInfo(it) }
        android.util.Log.i(
            "VisualAuditMemory",
            "$step javaUsed=${runtime.totalMemory() - runtime.freeMemory()} " +
                "javaMax=${runtime.maxMemory()} pssKb=${values.totalPss} " +
                "nativeAllocated=${android.os.Debug.getNativeHeapAllocatedSize()}"
        )
    }

    @Test fun deepHuntEntry() {
        logDeepHuntMemory("before-route")
        openCatalog("deep_hunt", "EXOPLANETS")
        ui.waitForIdle()
        logDeepHuntMemory("before-mono-screenshot")
        capture("deep-hunt-entry")
        logDeepHuntMemory("after-mono-screenshot")
        ui.onNodeWithText(trNow("TTV Gravitational Inversion"), useUnmergedTree = true)
            .performScrollTo().assertIsDisplayed().performTouchInput { click() }
        ui.waitForIdle()
        logDeepHuntMemory("before-ttv-screenshot")
        capture("hidden-planet-hunter-ttv")
        logDeepHuntMemory("after-ttv-screenshot")
    }

    @Test fun cameraFramesFromEmulator() {
        // This is a separate permission-granted path. The default ungranted route
        // still checks normal Compose synchronization and captures its dialog.
        openCatalog("ar_sky_camera", "TELESCOPES")
        val activity = ui.activityRule.scenario.let { scenario ->
            var current: MainActivity? = null
            scenario.onActivity { current = it }
            checkNotNull(current)
        }
        fun timestamp(view: android.view.View): Long {
            if (view is android.view.TextureView && view.isAvailable) {
                val value = view.surfaceTexture?.timestamp ?: 0L
                if (value > 0L) return value
            }
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) {
                    val value = timestamp(view.getChildAt(i))
                    if (value > 0L) return value
                }
            }
            return 0L
        }
        // A live preview is expected to draw continuously; check actual consumed
        // frame timestamps without requiring the continuously moving image to stop.
        val deadline = android.os.SystemClock.uptimeMillis() + 15_000
        var first = 0L
        var last = 0L
        while (android.os.SystemClock.uptimeMillis() < deadline) {
            instrumentation.runOnMainSync { last = timestamp(activity.window.decorView) }
            if (first == 0L && last > 0L) first = last
            else if (first > 0L && last > first) break
            android.os.SystemClock.sleep(120)
        }
        File(root, "camera-preview-frame-receipt.txt").writeText("first=$first\\nlast=$last\\n")
        capture("ar-camera-live-frame", waitForComposeIdle = false)
        check(first > 0 && last > first) { "No progressing Camera2 frame reached TextureView: first=$first last=$last" }
    }

    private fun catalogEvidence(id: String, dept: String) {
        openCatalog(id, dept)
        home().assertDoesNotExist()
        capture("catalog-$id")
    }

    @Test fun catalog_fits_summary() = catalogEvidence("fits_summary", "EXOPLANETS")
    @Test fun catalog_nasa_archive() = catalogEvidence("nasa_archive", "EXOPLANETS")
    @Test fun catalog_live_photometry() = catalogEvidence("live_photometry", "EXOPLANETS")
    @Test fun catalog_gaia_rescue() = catalogEvidence("gaia_rescue", "EXOPLANETS")
    @Test fun catalog_harmonic_stitcher() = catalogEvidence("harmonic_stitcher", "EXOPLANETS")
    @Test fun catalog_smart_scope() = catalogEvidence("smart_scope", "TELESCOPES")
    @Test fun catalog_telescope_goto() = catalogEvidence("telescope_goto", "TELESCOPES")
    @Test fun catalog_sky_radar() = catalogEvidence("sky_radar", "TELESCOPES")
    @Test fun catalog_ar_sky_camera() = catalogEvidence("ar_sky_camera", "TELESCOPES")
    @Test fun catalog_telescope_vision() = catalogEvidence("telescope_vision", "TELESCOPES")
    @Test fun catalog_plato_astero() = catalogEvidence("plato_astero", "LABORATORY")
    @Test fun catalog_roman_microlensing() = catalogEvidence("roman_microlensing", "LABORATORY")
    @Test fun catalog_climate_simulator() = catalogEvidence("climate_simulator", "LABORATORY")
    @Test fun catalog_exomoon_tidal() = catalogEvidence("exomoon_tidal", "LABORATORY")
    @Test fun catalog_biosignatures() = catalogEvidence("biosignatures", "LABORATORY")
    @Test fun catalog_black_holes() = catalogEvidence("black_holes", "COSMOLOGY")
    @Test fun catalog_big_bang() = catalogEvidence("big_bang", "COSMOLOGY")
    @Test fun catalog_space_weather() = catalogEvidence("space_weather", "COSMOLOGY")
    @Test fun catalog_research_archive() = catalogEvidence("research_archive", "COSMOLOGY")
}
