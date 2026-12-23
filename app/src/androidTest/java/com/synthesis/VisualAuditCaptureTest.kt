package com.synthesis

import com.synthesis.viewmodel.exoplanet.AdvancedTab
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.synthesis.ui.i18n.AppLanguageManager
import com.synthesis.viewmodel.exoplanet.DeepHuntTab
import com.synthesis.ui.i18n.trNow
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import com.synthesis.di.AppModule
import com.synthesis.data.local.entity.*
import kotlinx.coroutines.runBlocking
import org.junit.rules.TestRule
import org.junit.runners.model.Statement
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VisualAuditCaptureTest {
    @get:Rule(order = 1) val ui = createAndroidComposeRule<MainActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val stage = InstrumentationRegistry.getArguments().getString("visualStage", "after")
    private val focused = InstrumentationRegistry.getArguments().getString("visualFocused") == "true"
    private val expectedLayout = InstrumentationRegistry.getArguments().getString("visualLayout", "portrait")
    private val expectedFont = InstrumentationRegistry.getArguments().getString("visualFont", "1.0").toFloat()
    private val expectedLocale = InstrumentationRegistry.getArguments().getString("visualLocale", "en")
    private val root by lazy { File(instrumentation.targetContext.filesDir, "visual-audit/$stage").apply { mkdirs() } }
    @Before fun visualWorkflowOnly() {
        assumeTrue("Requires explicitly configured screenshot stage", InstrumentationRegistry.getArguments().containsKey("visualStage"))
        require(expectedLocale in setOf("ro", "en", "it", "de")) { "Unexpected audit locale: $expectedLocale" }
        if (AppLanguageManager.getCurrentEffectiveLanguage().code != expectedLocale) {
            selectAppLanguage(expectedLocale)
        }
        val vm = Runtime.getRuntime()
        val manager = instrumentation.targetContext.getSystemService(android.app.ActivityManager::class.java)
        android.util.Log.i(
            "VisualAuditMemory",
            "startup pid=${android.os.Process.myPid()} javaMax=${vm.maxMemory()} javaUsed=${vm.totalMemory() - vm.freeMemory()} memoryClass=${manager?.memoryClass} lowRam=${manager?.isLowRamDevice}"
        )
    }
    private fun tag(value: String) = ui.onNodeWithTag(value, useUnmergedTree = true)
    private fun home() = tag("home_content")
    private fun tap(value: String) { tag(value).assertIsDisplayed().performTouchInput { click() } }
    private fun selectAppLanguage(locale: String) {
        tap("top_language_button")
        tag("language_option_$locale").performScrollTo()
        tap("language_option_$locale")
        ui.waitUntil(timeoutMillis = 8_000) {
            AppLanguageManager.selectedLanguage.value.code == locale &&
                (locale == "system" || AppLanguageManager.getCurrentEffectiveLanguage().code == locale)
        }
        tag("top_language_button").assertIsDisplayed()
    }
    private fun capture(id: String, waitForComposeIdle: Boolean = true, locale: String = expectedLocale) {
        if (waitForComposeIdle) ui.waitForIdle()
        val image = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            File(root, "$id.png").outputStream().use {
                check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
            val configuration = instrumentation.targetContext.resources.configuration
            val wide = image.width > image.height
            val orientation = when (configuration.orientation) {
                android.content.res.Configuration.ORIENTATION_LANDSCAPE -> "landscape"
                android.content.res.Configuration.ORIENTATION_PORTRAIT -> "portrait"
                else -> "unknown"
            }
            val appLocale = AppLanguageManager.getCurrentEffectiveLanguage().code
            File(root, "capture-geometry.tsv").appendText(
                "$id\t${image.width}\t${image.height}\t$orientation\t${configuration.fontScale}\t${configuration.locales[0].toLanguageTag()}\t$appLocale\n"
            )
            check(appLocale == locale) { "$id: expected app locale $locale, got $appLocale" }
            check((wide == (expectedLayout == "landscape")) && orientation == expectedLayout &&
                kotlin.math.abs(configuration.fontScale - expectedFont) < 0.02f) {
                "$id: expected $expectedLayout at $expectedFont; actual ${image.width}x${image.height}, $orientation at ${configuration.fontScale}"
            }
        } finally { image.recycle() }
    }
    // Compose semantics can be current while system capture still reads the previous window buffer.
    private fun awaitAdvancedPanelFrames() {
        ui.waitForIdle()
        if (Build.VERSION.SDK_INT < 29) return // Visual workflow starts at API 30.
        val view = ui.activity.window.decorView
        repeat(2) {
            val submitted = CountDownLatch(1)
            instrumentation.runOnMainSync {
                check(view.isAttachedToWindow && view.isHardwareAccelerated) { "Panel has no hardware window" }
                view.viewTreeObserver.registerFrameCommitCallback { submitted.countDown() }
                view.invalidate()
            }
            check(submitted.await(3, TimeUnit.SECONDS)) { "No fresh Advanced Discovery frame was submitted" }
        }
    }

    private fun recordErgonomics(captureId: String, vararg anchors: String) {
        val density = instrumentation.targetContext.resources.displayMetrics.density
        val rows = anchors.joinToString(separator = "", transform = { anchor ->
            val bounds = tag(anchor).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            check(bounds.width > 0f && bounds.height > 0f)
            "$captureId\t$anchor\t${bounds.left / density}\t${bounds.top / density}\t" +
                "${bounds.width / density}\t${bounds.height / density}\n"
        })
        File(root, "ergonomic-visible-bounds.tsv").appendText(rows)
    }
    private fun recordVisibleErgonomics(captureId: String, vararg anchors: String) {
        val visible = anchors.filter { tag(it).isDisplayed() }
        if (visible.isNotEmpty()) recordErgonomics(captureId, *visible.toTypedArray())
    }
    private fun department(id: String) {
        home().performScrollToKey("home_department_selector")
        tag("home_departments").performScrollToNode(hasTestTag("home_department_$id"))
        tap("home_department_$id")
        tag("home_department_$id").assertIsSelected()
    }
    private fun openCatalog(id: String, dept: String, catalogCapture: String? = null) {
        if (dept != "EXOPLANETS") department(dept)
        val card = "catalog_item_$id"
        home().performScrollToKey(card)
        if (catalogCapture != null) {
            capture(catalogCapture)
            recordErgonomics(catalogCapture, "home_content", card)
        }
        tap(card)
    }

    @Test fun physicalTapCosmologyFromRawScrollAndCheckBounds() {
        capture("home")
        if (stage == "after") {
            recordVisibleErgonomics("home", "executive_mission_control_card", "sync_now_button",
                "mission_metric_sources", "mission_metric_gmst", "mission_metric_last")
            val width = instrumentation.targetContext.resources.configuration.screenWidthDp
            if (width <= 360 || (width < 480 && expectedFont > 1.15f)) {
                recordErgonomics("home", "home_toolbar_title", "home_identity_and_status")
            }
        }
        home().performScrollToNode(hasTestTag("home_departments"))
        tag("home_departments").performScrollToNode(hasTestTag("home_department_COSMOLOGY"))
        val chip = tag("home_department_COSMOLOGY").fetchSemanticsNode().boundsInRoot
        val fab = tag("fab_new_investigation").fetchSemanticsNode().boundsInRoot
        val intersects = chip.overlaps(fab)
        capture("home-cosmology-before-tap")
        val physical = runCatching { tap("home_department_COSMOLOGY"); tag("home_department_COSMOLOGY").assertIsSelected() }
        capture("home-cosmology-after-tap")
        File(root, "home-hit-test.txt").writeText("stage=$stage\nchip=$chip\nfab=$fab\noverlap=$intersects\nphysicalTapSelected=${physical.isSuccess}\n")
        assertFalse("FAB intersects the visible department chip", intersects)
        physical.getOrThrow()
    }

    @Test fun terraAndItsNewExplorers() {
        openCatalog("terra_frontier", "COSMOLOGY")
        val terra = tag("terra_content").assertIsDisplayed()
        for (tab in listOf("pipeline", "antarctica", "myths", "hadal", "mantle")) {
            terra.performScrollToKey("terra_tab_selector")
            val tabId = "terra_tab_$tab"
            tag(tabId).performScrollTo()
            tap(tabId)
            tag(tabId).assertIsSelected()
            capture("terra-$tab")
            recordErgonomics("terra-$tab", "terra_content", tabId)
        }
        terra.performScrollToKey("terra_tab_selector")
        tag("terra_tab_pipeline").performScrollTo()
        tap("terra_tab_pipeline")
        tag("terra_tab_pipeline").assertIsSelected()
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
        val xilon = tag("xilon_content").assertIsDisplayed()
        // Compose semantics can switch before the Android window presents the next frame.
        instrumentation.uiAutomation.waitForIdle(300, 3_000)
        xilon.assertIsDisplayed()
        capture("xilon-discovery")
        if (stage == "after") {
            tag("xilon_title").assertIsDisplayed()
            tag("xilon_scan_button").assertIsDisplayed()
            recordErgonomics("xilon-discovery", "xilon_title", "xilon_scan_button")
            xilon.performScrollToKey("xilon_service_information")
            tag("xilon_ai_status").performScrollTo().assertIsDisplayed()
            capture("xilon-service-information")
        }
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
        tap("investigation_title")
        if (focused) tag("investigation_title").assertIsFocused()
        tag("investigation_title").performTextInput("Visual audit, not a saved investigation")
        val keyboardOwner = ui.activity
        try {
            ui.waitUntil(timeoutMillis = 8_000) {
                var visible = false
                instrumentation.runOnMainSync {
                    visible = ViewCompat.getRootWindowInsets(keyboardOwner.window.decorView)
                        ?.isVisible(WindowInsetsCompat.Type.ime()) == true
                }
                visible
            }
        } catch (failure: Exception) {
            // Collect the failing live window and IME before instrumentation tears it down.
            // A capture failure must never replace or clear the original assertion.
            runCatching {
                for ((cmd, file) in listOf(
                    "dumpsys input_method" to "ime-failure-input-method.txt",
                    "dumpsys window displays" to "ime-failure-displays.txt",
                    "dumpsys window windows" to "ime-failure-windows.txt",
                )) {
                    ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(cmd)).use { input ->
                        File(root, file).outputStream().use { output -> input.copyTo(output) }
                    }
                }
            }
            runCatching { capture("new-investigation-keyboard-timeout", waitForComposeIdle = false) }
            throw failure
        }
        capture("new-investigation-keyboard")
        if (focused) {
            tag("investigation_query").performScrollTo().assertIsDisplayed()
            tag("investigation_query").performTouchInput { click() }
            tag("investigation_query").assertIsFocused().performTextInput("Synthetic interface check")
            tag("investigation_submit").performScrollTo().assertIsDisplayed().assertIsEnabled()
            capture("new-investigation-submit-with-keyboard")
        }
    }

    @Test fun supportedLanguagePickerAndHome() {
        for (locale in listOf("ro","it","de","en","system")) {
            selectAppLanguage(locale)
            val actual = AppLanguageManager.getCurrentEffectiveLanguage().code
            capture("home-locale-$locale", locale = actual)
            tap("top_language_button")
            capture("language-dialog-$locale", locale = actual)
            tag("language_dialog_close").assertIsDisplayed()
            tap("language_dialog_close")
        }
        selectAppLanguage(expectedLocale)
    }

    @Test fun archives() {
        tap("home_nav_exoplanets")
        capture("exoplanet-archive")
        if (stage == "after" && expectedFont > 1.15f &&
            instrumentation.targetContext.resources.configuration.screenWidthDp <= 400
        ) {
            recordErgonomics("exoplanet-archive", "archive_compact_toolbar", "archive_scroll_identity")
        }
        if (stage == "after") {
            tag("archive_scroll_content").performScrollToNode(hasTestTag("archive_fetch_scope"))
        }
        tag("archive_fetch_scope").assertIsDisplayed()
        capture("exoplanet-archive-fetch-provenance")
        recordVisibleErgonomics("exoplanet-archive-fetch-provenance", "archive_fetch_scope", "trigger_ephemeris_sync_button")
        if (stage == "after") {
            val archive = tag("archive_scroll_content")
            archive.performScrollToNode(hasTestTag("archive_search_scope"))
            capture("exoplanet-archive-search")
            recordErgonomics("exoplanet-archive-search", "archive_search_field", "archive_search_scope")
        }
        if (stage == "after") {
            val archive = tag("archive_scroll_content")
            ui.waitUntil(timeoutMillis = 18_000) {
                ui.onAllNodesWithTag("archive_combined_ready", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            archive.performScrollToNode(hasTestTag("archive_combined_counts"))
            tag("archive_combined_counts").assertIsDisplayed()
            // Exercise the real viewport/orientation/font-scale in this
            // existing emulator matrix, separately from constrained-card
            // Compose measurements. No artificial density override here.
            archive.performScrollToNode(hasTestTag("archive_record_title"))
            val titleNodes = ui.onAllNodesWithTag("archive_record_title", useUnmergedTree = true)
            val cardNodes = ui.onAllNodesWithTag("archive_record_card", useUnmergedTree = true)
            val observedTitle = titleNodes.onFirst()
            val observedCard = cardNodes.onFirst()
            val titleBounds = observedTitle.getUnclippedBoundsInRoot()
            val cardBounds = observedCard.getUnclippedBoundsInRoot()
            val titleWidth = titleBounds.right - titleBounds.left
            val cardWidth = cardBounds.right - cardBounds.left
            check(kotlin.math.abs((titleWidth - cardWidth).value + 24f) <= 1f) {
                "Archive title does not occupy full card content width: title=$titleWidth card=$cardWidth"
            }
            capture("exoplanet-archive-record-layout")
            archive.performScrollToNode(hasTestTag("archive_combined_counts"))
            if (ui.onAllNodesWithTag("archive_combined_next").fetchSemanticsNodes().isNotEmpty()) {
                tag("archive_combined_next").performScrollTo()
                tap("archive_combined_next")
                ui.waitUntil(timeoutMillis = 18_000) {
                    ui.onAllNodesWithTag("archive_combined_previous").fetchSemanticsNodes().isNotEmpty()
                }
                tag("archive_combined_previous").performScrollTo()
                capture("exoplanet-archive-combined-second-page")
                tap("archive_combined_previous")
            }
        }
        tap("exoplanet_dashboard")
        tag("exoplanet_dashboard_back").assertExists()
        // When an official disk generation exists, exercise its new native chart
        // too, then select the combined chart targeted by this existing WebView probe.
        val combinedScope = hasTestTag("dashboard_combined_scope")
        if (stage == "after" && ui.onAllNodes(combinedScope).fetchSemanticsNodes().isNotEmpty()) {
            ui.waitUntil(timeoutMillis = 18_000) {
                ui.onAllNodes(hasTestTag("dashboard_nasa_radius_distribution")).fetchSemanticsNodes().isNotEmpty()
            }
            capture("exoplanet-dashboard-nasa-disk")
            tag("dashboard_nasa_period_radius_density").performScrollTo().assertIsDisplayed()
            capture("exoplanet-dashboard-nasa-period-radius")
            tap("dashboard_combined_scope")
        }
        if (stage == "after") {
            ui.waitUntil(timeoutMillis = 18_000) {
                ui.onAllNodesWithTag("dashboard_mixed_detail_toggle").fetchSemanticsNodes().isNotEmpty()
            }
            capture("exoplanet-dashboard-mixed-density")
            tap("dashboard_mixed_detail_toggle")
        }
        val dashboardOwner = ui.activity
        val dashboardProbe = java.util.concurrent.atomic.AtomicReference("webview_absent")
        fun webView(v: android.view.View): android.webkit.WebView? {
            if (v is android.webkit.WebView) return v
            if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) webView(v.getChildAt(i))?.let { return it }
            }
            return null
        }
        try {
            ui.waitUntil(timeoutMillis = 18_000) {
                instrumentation.runOnMainSync {
                    webView(dashboardOwner.window.decorView)?.let { view ->
                        dashboardProbe.compareAndSet("webview_absent", "webview_waiting_for_javascript")
                        view.evaluateJavascript(
                            "(typeof TOTAL_CHART_ELIGIBLE === 'undefined' ? 'unknown' : String(TOTAL_CHART_ELIGIBLE)) + ':' + document.querySelectorAll('svg circle[data-idx]').length + ':' + document.readyState"
                        ) { dashboardProbe.set(it.trim('"')) }
                    }
                }
                val fields = dashboardProbe.get().split(':')
                (fields.getOrNull(0)?.toIntOrNull() ?: 0) > 0 &&
                    (fields.getOrNull(1)?.toIntOrNull() ?: 0) > 0
            }
        } catch (failure: ComposeTimeoutException) {
            capture("exoplanet-dashboard-timeout", waitForComposeIdle = false)
            throw IllegalStateException("Dashboard did not draw catalog points: ${dashboardProbe.get()}", failure)
        } finally {
            File(root, "exoplanet-dashboard-probe.txt").writeText(dashboardProbe.get() + "\n")
        }
        capture("exoplanet-dashboard-populated")
        tap("exoplanet_dashboard_back")
        tap("exoplanet_back")
        tap("home_nav_research")
        tag("research_favorites").assertExists()
        capture("research-archive")
    }

    @Test fun advancedMenuAndJwstEntry() {
        openCatalog("jwst_spectroscopy", "LABORATORY")
        ui.waitUntil(timeoutMillis = 5_000) {
            ui.onAllNodesWithTag("home_content", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
        }
        tag("advanced_modules_open").assertIsDisplayed()
        capture("jwst-spectroscopy-entry")
        recordErgonomics("jwst-spectroscopy-entry", "advanced_modules_open")
        tap("advanced_modules_open")
        tag("advanced_modules_list").assertExists()
        capture("advanced-discovery-modules")
        if (stage == "after") {
            recordErgonomics("advanced-discovery-modules", "advanced_modules_close")
            tap("advanced_modules_close")
        } else {
            visualShell("input keyevent 4")
        }
        ui.waitUntil(timeoutMillis = 5_000) {
            ui.onAllNodesWithTag("advanced_modules_list", useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        }
        tag("advanced_modules_list").assertDoesNotExist()
        android.util.Log.i("VisualAuditRoute", "advanced: catalog closed; scrolling to atmosphere card")
        val jwst = jwstComparatorList()
        jwst.performScrollToKey("atmosphere-decoder-provenance")
        tag("atmosphere_decoder").assertIsDisplayed()
        ui.waitUntil(timeoutMillis = 15_000) {
            ui.onAllNodesWithTag("atmosphere_decoder_export", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        android.util.Log.i("VisualAuditRoute", "advanced: atmosphere card reached; scrolling to real spectrum bin")
        jwst.performScrollToKey("atmosphere-decoder-measurement")
        tag("atmosphere_decoder_bin").assertIsDisplayed()
        capture("atmosphere-decoder-populated")
        if (stage == "after") {
            val modes = listOf("jwst_select_comparator", "jwst_select_models")
            recordErgonomics("atmosphere-decoder-populated", *modes.toTypedArray())
            tap(modes[1])
            tag(modes[1]).assertIsSelected()
            capture("jwst-models-mode")
            tap(modes[0])
            tag(modes[0]).assertIsSelected()
        }
    }

    @Test fun physicalAdvancedCatalogSelection() {
        openCatalog("plato_astero", "LABORATORY")
        tap("advanced_modules_open")
        val catalog = tag("advanced_modules_list").assertIsDisplayed()
        val jwst = "advanced_module_JWST_SPECTROSCOPY"
        catalog.performScrollToNode(hasTestTag(jwst))
        tag(jwst).performScrollTo().assertIsDisplayed()
        capture("advanced-catalog-physical-selection")
        recordErgonomics("advanced-catalog-physical-selection", "advanced_modules_list", jwst)
        tap(jwst)
        tag("advanced_modules_list").assertDoesNotExist()
        jwstComparatorList().performScrollToKey("atmosphere-decoder-provenance")
        tag("atmosphere_decoder").assertIsDisplayed()
        capture("advanced-catalog-jwst-selected")
    }

    @Test fun livePhotometryOfficialWasp12() {
        openCatalog("live_photometry", "EXOPLANETS")
        val fresh = stage == "after"
        val emptyLabel = trNow("SESIUNE GOALĂ (FĂRĂ DATE)")
        val list = if (fresh) tag("live_photometry_list") else ui.onNode(
            hasScrollToIndexAction() and hasAnyDescendant(hasText(emptyLabel)),
            useUnmergedTree = true
        )
        if (fresh) list.performScrollToKey("photometry-actions") else list.performScrollToIndex(1)
        val importAction = if (fresh) tag("photometry_import") else
            ui.onNodeWithText(trNow("ÎNCARCĂ DATE REALE"))
        importAction.assertIsDisplayed().performTouchInput { click() }
        val archiveAction = if (fresh) tag("photometry_import_wasp12") else
            ui.onNodeWithText(trNow("TESS S20: WASP-12 b"))
        // Keep the before shot even when the baseline clips the import action.
        capture("photometry-wasp12-archive-dialog")
        if (fresh) archiveAction.performScrollTo()
        archiveAction.assertIsDisplayed().performTouchInput { click() }
        val ok = ui.onNodeWithText(trNow("AM ÎNȚELES"))
        ui.waitUntil(timeoutMillis = 65_000) { ok.isDisplayed() }
        capture("photometry-wasp12-import-result")
        val archiveLabel = trNow("OBSERVAȚII TESS VERIFICATE DIN ARHIVĂ")
        if (fresh) {
            // The generic dialog also reports errors. Do not mistake its button for a FITS receipt.
            val report = tag("advanced_lab_alert_message").assertExists()
                .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(" ") { it.text }
            android.util.Log.i("VisualAuditRoute", "WASP12 archive import: $report")
            check("WASP-12 b" in report && Regex("""\b[1-9]\d+\b""").containsMatchIn(report)) {
                "WASP-12 archive import was not confirmed: $report"
            }
        }
        ok.assertIsDisplayed().performTouchInput { click() }

        val archiveBadge = if (fresh) tag("live_photometry_provenance_badge") else
            ui.onNodeWithText(archiveLabel, useUnmergedTree = true)
        val target = if (fresh) tag("live_photometry_target") else
            ui.onNodeWithText("TIC 86396382", substring = true, useUnmergedTree = true)
        if (fresh) {
            list.performScrollToKey("photometry-provenance")
            archiveBadge.assertTextEquals(archiveLabel).performScrollTo()
        } else {
            ui.onNode(hasScrollToIndexAction(), useUnmergedTree = true).performScrollToIndex(0)
        }
        archiveBadge.assertIsDisplayed()
        awaitAdvancedPanelFrames()
        capture("photometry-wasp12-real-provenance")
        if (fresh) {
            if (!target.isDisplayed()) {
                list.performTouchInput {
                    swipeUp(startY = height * 0.80f, endY = height * 0.40f, durationMillis = 350)
                }
            }
            target.assertTextContains("TIC 86396382", substring = true).assertIsDisplayed()
            capture("photometry-wasp12-real-target")
        } else {
            target.assertIsDisplayed()
        }

        val loadedList = if (fresh) list else ui.onNode(
            hasScrollToIndexAction() and hasAnyDescendant(hasText(trNow("OBSERVAȚII TESS VERIFICATE DIN ARHIVĂ"))),
            useUnmergedTree = true
        )
        if (fresh) loadedList.performScrollToKey("light-curve") else loadedList.performScrollToIndex(2)
        val countPrefix = trNow("Puncte valide: 0").substringBeforeLast('0')
        val countNode = ui.onNodeWithText(countPrefix, substring = true, useUnmergedTree = true)
        val count = countNode.assertExists().fetchSemanticsNode().config[SemanticsProperties.Text]
            .firstNotNullOfOrNull { it.text.removePrefix(countPrefix).trim().toIntOrNull() }
        check(count != null && count >= 40) { "Expected ≥40 valid WASP-12 archive measurements, got $count" }
        if (fresh) {
            tag("live_photometry_empty_plot").assertDoesNotExist()
            tag("live_photometry_populated_plot").performScrollTo().assertIsDisplayed()
            recordErgonomics("photometry-wasp12-populated", "live_photometry_populated_plot")
        }
        awaitAdvancedPanelFrames()
        capture("photometry-wasp12-populated")
        if (fresh) {
            for (id in listOf("photometry_flux_axis_max", "photometry_flux_axis_min",
                "photometry_time_axis_min", "photometry_time_axis_max")) {
                tag(id).performScrollTo().assertIsDisplayed()
            }
            awaitAdvancedPanelFrames()
            capture("photometry-wasp12-numeric-axes")
            tag("photometry_plot_legend").performScrollTo().assertIsDisplayed()
            tag("photometry_mid_bjd").performScrollTo().assertIsDisplayed()
            awaitAdvancedPanelFrames()
            capture("photometry-wasp12-legend-and-bjd")
            loadedList.performScrollToKey("photometry-exports")
            listOf("photometry_ground_etd", "photometry_ground_aavso_diag", "photometry_ground_aavso_exoplanet",
                "photometry_ground_tfop").forEach { label -> tag(label).assertIsNotEnabled() }
            tag("photometry_archive_votable").assertIsEnabled()
        }
        File(root, "photometry-wasp12-receipt.txt").writeText(
            "tic=86396382\nproduct=tess2019357164649-s0020-0000000086396382-0165-s_lc.fits\n" +
                "sector=20\nflux=PDCSAP_FLUX\ncadenceSeconds=120\nvalidPoints=$count\n"
        )
    }

    private fun auditAdvancedCatalogPartition(part: Int) {
        openCatalog("plato_astero", "LABORATORY")
        val registry = AdvancedTab.catalogModules
        check(registry.isNotEmpty())
        val modules = registry.filterIndexed { index, _ -> index % 3 == part }
            .sortedBy { it == AdvancedTab.AR_SKY_CAMERA }
        check(modules.isNotEmpty())
        for (module in modules) {
            tap("advanced_modules_open")
            val catalog = tag("advanced_modules_list").assertIsDisplayed()
            val row = "advanced_module_${module.name}"
            catalog.performScrollToKey(module.name)
            tag(row).performScrollTo().assertIsDisplayed()
            val title = "advanced-registry-${module.name.lowercase()}"
            capture("$title-catalog")
            recordErgonomics("$title-catalog", "advanced_modules_list", row)
            tap(row)
            tag("advanced_modules_list").assertDoesNotExist()
            if (module == AdvancedTab.AR_SKY_CAMERA) {
                tag("skyar_back_button").assertExists()
            } else if (stage == "after") {
                tag("advanced_panel_${module.name}").assertIsDisplayed()
                tag("advanced_selected_tab_${module.name}").assertIsSelected()
            } else {
                ui.onNode(isSelected() and hasAnyDescendant(hasText(trNow(module.title))),
                    useUnmergedTree = true
                ).assertExists()
            }
            val metricGrid = if (stage == "after") when (module) {
                AdvancedTab.BIG_BANG_COSMOLOGY -> "cosmology_planck_metrics"
                AdvancedTab.SPACE_WEATHER -> "noaa_solar_metrics"
                else -> null
            } else null
            // The FLRW snapshot is computed by produceState on Dispatchers.Default.
            // Two submitted frames do not prove that the calculation completed:
            // a real CI capture showed only the progress indicator. Await the
            // actual metric node before the capture; missing content still fails.
            if (metricGrid != null) {
                ui.waitUntil(timeoutMillis = 30_000) {
                    ui.onAllNodesWithTag(metricGrid, useUnmergedTree = true)
                        .fetchSemanticsNodes().isNotEmpty()
                }
            }
            awaitAdvancedPanelFrames()
            capture("$title-panel")
            if (stage == "after" && module != AdvancedTab.AR_SKY_CAMERA) {
                recordErgonomics("$title-panel", "advanced_lab_header")
                recordVisibleErgonomics("$title-panel", "advanced_access_badge")
                if (metricGrid != null) {
                    tag(metricGrid).performScrollTo().assertIsDisplayed()
                    awaitAdvancedPanelFrames()
                    capture("$title-metric-grid")
                    recordVisibleErgonomics("$title-metric-grid", metricGrid,
                        *List(3) { "${metricGrid}_$it" }.toTypedArray())
                    if(module == AdvancedTab.BIG_BANG_COSMOLOGY) {
                        tag("cosmology_pre_recombination").performScrollTo().assertIsDisplayed()
                        tap("cosmology_pre_recombination")
                        ui.waitUntil(timeoutMillis = 30_000) {
                            ui.onAllNodesWithTag("cosmology_extrapolation_warning", useUnmergedTree = true)
                                .fetchSemanticsNodes().isNotEmpty()
                        }
                        tag("cosmology_validated_domain").assertDoesNotExist()
                        tag("cosmology_pending_result").assertDoesNotExist()
                        tag("cosmology_extrapolation_warning").performScrollTo().assertIsDisplayed()
                        awaitAdvancedPanelFrames()
                        capture("$title-extrapolation")
                    }
                }
                if (module == AdvancedTab.PLATO_ASTEROSEISMOLOGY) {
                    tag("plato_panel_title").assertIsDisplayed()
                    recordErgonomics("$title-panel", "plato_panel_title", "advanced_selected_tab_${module.name}")
                    if (expectedLayout == "portrait" && expectedFont >= 1.3f &&
                        instrumentation.targetContext.resources.configuration.screenWidthDp <= 420) {
                        tag("advanced_selected_tab_${module.name}").assertContentDescriptionEquals(trNow(module.title))
                    }
                }
                if (module == AdvancedTab.SKY_RADAR) {
                    tag("sky_radar_heading").assertIsDisplayed()
                    recordErgonomics("$title-panel", "sky_radar_heading")
                }
                if (module == AdvancedTab.MAST_SYNC) {
                    tag("mast_sync_target").performScrollTo().assertIsDisplayed()
                    awaitAdvancedPanelFrames()
                    capture("$title-target")
                    recordErgonomics("$title-target", "mast_sync_target")
                }
                if (module == AdvancedTab.SMART_SCOPE) {
                    tag("smart_scope_endpoints").performScrollTo().assertIsDisplayed()
                    awaitAdvancedPanelFrames()
                    capture("$title-endpoints")
                    recordVisibleErgonomics("$title-endpoints",
                        "smart_scope_endpoints", "smart_scope_ip", "smart_scope_port")
                }
                if (module == AdvancedTab.LIVE_PHOTOMETRY) {
                    recordVisibleErgonomics("$title-panel", "live_photometry_status")
                    // The clean emulator enters an empty session. Do not render punctuation
                    // or label-only rows as if the observer and instrument were configured.
                    ui.onNodeWithText(trNow("No photometry session loaded"), substring = true,
                        useUnmergedTree = true).assertExists()
                    tag("live_photometry_metadata").assertDoesNotExist()
                    tag("live_photometry_list").performScrollToKey("light-curve")
                    tag("live_photometry_empty_plot").performScrollTo().assertIsDisplayed()
                    tag("live_photometry_populated_plot").assertDoesNotExist()
                    awaitAdvancedPanelFrames()
                    capture("$title-empty-light-curve")
                    recordErgonomics("$title-empty-light-curve", "live_photometry_empty_plot")
                    tag("live_photometry_list").performScrollToKey("measured-metrics")
                    tag("live_photometry_measured_metrics").assertIsDisplayed()
                    val firstMetric = tag("live_photometry_metric_0").assertIsDisplayed()
                        .fetchSemanticsNode().boundsInRoot
                    val secondMetric = tag("live_photometry_metric_1").assertIsDisplayed()
                        .fetchSemanticsNode().boundsInRoot
                    if (expectedLayout == "portrait" && expectedFont >= 1.95f &&
                        instrumentation.targetContext.resources.configuration.screenWidthDp <= 330) {
                        val thirdMetric = tag("live_photometry_metric_2").assertIsDisplayed()
                            .fetchSemanticsNode().boundsInRoot
                        check(firstMetric.top == secondMetric.top && secondMetric.left > firstMetric.right &&
                            thirdMetric.top > firstMetric.top && thirdMetric.left == firstMetric.left) {
                            "The narrow, large-font photometry grid did not reflow to two readable columns"
                        }
                    }
                    awaitAdvancedPanelFrames()
                    capture("$title-measured-metrics")
                    recordVisibleErgonomics("$title-measured-metrics", "live_photometry_measured_metrics",
                        *(0..5).map { "live_photometry_metric_$it" }.toTypedArray())

                }
            }
            if (stage == "after" && module == AdvancedTab.FITS_SUMMARY) {
                recordVisibleErgonomics("$title-panel", "fits_load_action")
                tag("fits_supported_formats").assertExists()
                tag("fits_import_actions").performScrollTo().assertIsDisplayed()
                capture("$title-import-actions")
                recordVisibleErgonomics("$title-import-actions", "fits_load_action", "fits_vision_action")
                tag("fits_pdf_actions").performScrollTo().assertIsDisplayed()
                for (id in listOf("fits_export_action", "fits_share_action", "fits_open_action")) {
                    tag(id).assertIsNotEnabled()
                }
                capture("$title-pdf-actions")
                recordVisibleErgonomics("$title-pdf-actions", "fits_export_action", "fits_share_action", "fits_open_action")
            }
            if (stage == "after" && module == AdvancedTab.TECHNOSIGNATURES) {
                val results = tag("technosignature_results")
                if (results.isDisplayed()) {
                    results.performScrollToKey("technosignature_0")
                    val heading = "technosignature_heading_0"
                    val badge = "technosignature_badge_0"
                    tag(heading).assertIsDisplayed()
                    awaitAdvancedPanelFrames()
                    capture("$title-first-result")
                    recordErgonomics("$title-first-result", heading)
                    if (tag(badge).isDisplayed()) {
                        recordErgonomics("$title-first-result", badge)
                    } else {
                        // A short viewport can require scrolling to the status below the title.
                        // Preserve the original viewport evidence; verify the badge after a real swipe.
                        repeat(3) {
                            if (!tag(badge).isDisplayed()) {
                                results.performTouchInput {
                                    swipeUp(startY = height * 0.80f, endY = height * 0.30f, durationMillis = 350)
                                }
                            }
                        }
                        tag(badge).assertIsDisplayed()
                        awaitAdvancedPanelFrames()
                        capture("$title-first-result-scrolled")
                        recordErgonomics("$title-first-result-scrolled", badge)
                    }
                }
            }
            File(root, "advanced-module-routes.tsv").appendText(
                "${module.name}\t${if (module.isFreeTier) "FREE" else "TRIAL_OR_ENTITLED"}\tOPENED\n"
            )
        }
    }

    @Test fun advancedCatalogPartition0() = auditAdvancedCatalogPartition(0)
    @Test fun advancedCatalogPartition1() = auditAdvancedCatalogPartition(1)
    @Test fun advancedCatalogPartition2() = auditAdvancedCatalogPartition(2)

    private fun jwstComparatorList(): SemanticsNodeInteraction =
        if (stage == "after") tag("jwst_comparator_content")
        else ui.onNode(hasScrollToIndexAction(), useUnmergedTree = true)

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
        openCatalog("deep_hunt", "EXOPLANETS", catalogCapture = "home-catalog-deep-hunt")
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

    @Test fun deepHuntEveryTab() {
        openCatalog("deep_hunt", "EXOPLANETS")
        DeepHuntTab.entries.forEach { tab ->
            val selector = "deep_hunt_tab_${tab.name}"
            tag(selector).performScrollTo()
            tap(selector)
            tag(selector).assertIsSelected()
            tag("deep_hunt_pane_${tab.name}").assertIsDisplayed()
            val captureId = "deep-hunt-tab-${tab.name.lowercase(java.util.Locale.ROOT)}"
            capture(captureId)
            recordErgonomics(captureId, selector, "deep_hunt_pane_${tab.name}")
        }
    }

    @Test fun xilonTargetPanes() {
        openCatalog("xilon_ai", "EXOPLANETS")
        val list = tag("xilon_content")
        for (pane in listOf("pure_tic", "nasa_curated", "transit_planner")) {
            val selector = "tab_$pane"
            list.performScrollToNode(hasTestTag(selector))
            tag(selector).performScrollTo()
            tap(selector)
            tag(selector).assertIsSelected()
            val panel = "xilon_pane_$pane"
            list.performScrollToNode(hasTestTag(panel))
            tag(panel).performScrollTo()
            tag(panel).assertIsDisplayed()
            capture("xilon-pane-$pane")
        }
    }

    @Test fun cameraFramesFromEmulator() {
        // Different from the ordinary AR entry test: grant through the actual
        // Android permission UI, using pointer taps rather than a shell grant.
        val scenario = ui.activityRule.scenario
        var openedActivity: MainActivity? = null
        scenario.onActivity { openedActivity = it }
        val activity = checkNotNull(openedActivity)
        fun boundsBeforeTap() {
            department("TELESCOPES")
            home().performScrollToKey("catalog_item_ar_sky_camera")
            tag("catalog_item_ar_sky_camera").performScrollTo()
            capture("ar-camera-catalog-entry")
            tap("catalog_item_ar_sky_camera")
        }
        boundsBeforeTap()
        val appConsent = tag("grant_camera_permission_button")
        val hasCamera = {
            androidx.core.content.ContextCompat.checkSelfPermission(activity, android.Manifest.permission.CAMERA) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (focused) check(!hasCamera()) { "Focused camera test must start without a permission grant" }
        if (!hasCamera()) {
            ui.waitUntil(timeoutMillis = 6_000) {
                ui.onAllNodesWithTag("grant_camera_permission_button", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            capture("ar-camera-app-permission")
            if (stage == "after") {
                recordErgonomics("ar-camera-app-permission",
                    "grant_camera_permission_button", "use_stellar_sim_button")
            }
            appConsent.assertIsDisplayed().performTouchInput { click() }
            val automation = instrumentation.uiAutomation
            val serviceInfo = automation.serviceInfo
            val savedFlags = serviceInfo.flags
            serviceInfo.flags = savedFlags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            automation.serviceInfo = serviceInfo
            fun clickPermissionButton(): Boolean {
                val roots = sequenceOf(automation.rootInActiveWindow) +
                    automation.windows.asSequence().map { it.root }
                val packages = listOf("com.android.permissioncontroller", "com.google.android.permissioncontroller")
                val button = roots.filterNotNull().flatMap { tree ->
                    packages.asSequence().flatMap { pkg ->
                        sequenceOf("permission_allow_foreground_only_button", "permission_allow_button").flatMap { id ->
                            tree.findAccessibilityNodeInfosByViewId("$pkg:id/$id").asSequence()
                        }
                    }
                }.firstOrNull { it.isVisibleToUser && it.isEnabled } ?: return false
                val bounds = android.graphics.Rect().also(button::getBoundsInScreen)
                val down = android.os.SystemClock.uptimeMillis()
                for (action in intArrayOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP)) {
                    val event = android.view.MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(),
                        action, bounds.exactCenterX(), bounds.exactCenterY(), 0)
                    event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                    try { check(automation.injectInputEvent(event, true)) { "Android permission tap rejected" } }
                    finally { event.recycle() }
                }
                return true
            }
            var permissionTaps = 0
            var nextTap = 0L
            // A live preview must be available without exposing location.
            try {
                ui.waitUntil(timeoutMillis = 18_000) {
                    if (hasCamera()) return@waitUntil true
                    val now = android.os.SystemClock.uptimeMillis()
                    if (permissionTaps < 4 && now >= nextTap && clickPermissionButton()) {
                        permissionTaps++
                        nextTap = now + 500
                    }
                    false
                }
            } catch (_: ComposeTimeoutException) {
                if (!hasCamera()) capture("ar-camera-native-permission-timeout", waitForComposeIdle = false)
            } finally {
                serviceInfo.flags = savedFlags
                automation.serviceInfo = serviceInfo
            }
            check(hasCamera()) { "Camera permission did not follow the real permission taps ($permissionTaps)" }
        }
        val locationGranted = listOf(android.Manifest.permission.ACCESS_FINE_LOCATION,
            android.Manifest.permission.ACCESS_COARSE_LOCATION).any { permission ->
            androidx.core.content.ContextCompat.checkSelfPermission(activity, permission) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        check(!locationGranted) { "Camera-only audit unexpectedly granted location permission" }
        var texturesSeen = 0
        var availableTexturesSeen = 0
        fun timestamp(view: android.view.View): Long {
            if (view is android.view.TextureView) {
                texturesSeen++
                if (view.isAvailable) {
                    availableTexturesSeen++
                    val value = view.surfaceTexture?.timestamp ?: 0L
                    if (value > 0L) return value
                }
            }
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) {
                    val value = timestamp(view.getChildAt(i))
                    if (value > 0L) return value
                }
            }
            return 0L
        }
        // Native permission taps use UiAutomation, not the Compose test API.
        // waitUntil advances pending Compose work without requiring continuous
        // preview or sensors to become idle. Frame timestamps remain real.
        var first = 0L
        var last = 0L
        try {
            ui.waitUntil(timeoutMillis = 15_000) {
                instrumentation.runOnMainSync {
                    texturesSeen = 0
                    availableTexturesSeen = 0
                    val resumed = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
                        .filterIsInstance<MainActivity>().lastOrNull()
                    last = timestamp((resumed ?: activity).window.decorView)
                }
                if (first == 0L && last > 0L) first = last
                first > 0L && last > first
            }
        } catch (_: ComposeTimeoutException) {
            // Preserve the receipt and failure screenshot before the required
            // assertion below fails. A dormant view never counts as a preview.
        }
        val frameReceipt = "first=$first\nlast=$last\ntextures=$texturesSeen\navailable=$availableTexturesSeen\ngranted=${hasCamera()}\n"
        File(root, "camera-preview-frame-receipt.txt").writeText(frameReceipt)
        capture("ar-camera-live-frame", waitForComposeIdle = false)
        check(first > 0 && last > first) { "No progressing Camera2 frame reached TextureView: ${frameReceipt.trim().replace('\n', ' ')}" }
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
    @Test fun catalog_ar_sky_camera() {
        catalogEvidence("ar_sky_camera", "TELESCOPES")
        if (stage == "after") {
            val simulate = tag("use_stellar_sim_button")
            simulate.assertIsDisplayed().performTouchInput { click() }
            tag("ar_camera_permission_dialog").assertDoesNotExist()
            val action = tag("skyar_goto_button").assertIsDisplayed().fetchSemanticsNode()
            val density = instrumentation.targetContext.resources.displayMetrics.density
            check(action.boundsInRoot.height + 1f >= action.size.height &&
                action.boundsInRoot.height + 1f >= 48f * density) {
                "Target action is vertically clipped or smaller than its 48 dp touch target"
            }
            capture("ar-target-controls")
            recordErgonomics("ar-target-controls", "skyar_goto_button")
        }
    }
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

    private val visualFixtureId = "visual-audit-seeded-investigation"
    private val visualFixtureTitle = "TEST: local investigation fixture"

    private fun visualShell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .bufferedReader().use { it.readText() }

    @get:Rule(order = 0)
    val isolatedDetailFixture = TestRule { base, description ->
        object : Statement() {
            override fun evaluate() {
                if (description.methodName !in setOf("investigationRoutesWithLocalRoomFixture", "proPaywallFromHomeWithoutPurchase")) {
                    base.evaluate(); return
                }
                assumeTrue(InstrumentationRegistry.getArguments().containsKey("visualStage"))
                assumeTrue(Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"))
                val cm = requireNotNull(instrumentation.targetContext.getSystemService(ConnectivityManager::class.java))
                val wifi = visualShell("settings get global wifi_on").trim()
                val mobile = visualShell("settings get global mobile_data").trim()
                val network = cm.getNetworkCapabilities(cm.activeNetwork)
                val wifiWasEnabled = (wifi.toIntOrNull() ?: 0) > 0 ||
                    network?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
                val mobileWasEnabled = mobile == "1" ||
                    network?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
                val seed = description.methodName == "investigationRoutesWithLocalRoomFixture"
                try {
                    visualShell("svc wifi disable")
                    visualShell("svc data disable")
                    val deadline = SystemClock.elapsedRealtime() + 15_000
                    while (cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
                        SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(150)
                    check(cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true)
                    if (seed) {
                        clearVisualFixture()
                        withVisualDatabase { db ->
                            val now = System.currentTimeMillis()
                            runBlocking {
                                db.investigationDao().insert(InvestigationEntity(visualFixtureId, visualFixtureTitle,
                                    "Synthetic fixture. Not a scientific result.", "ACTIVE", now, now, 0, 0, 0f))
                                db.observationDao().insert(ObservationEntity(
                                    "$visualFixtureId-obs", visualFixtureId, "test-fixture", "TEST ONLY", "Synthetic input",
                                    now, null, null, null, 2.0, "test unit", 1.0, 1.0, "", "Synthetic input", 0.1f, "ASTRONOMICAL"))
                                db.evidenceNodeDao().insert(EvidenceNodeEntity(
                                    "$visualFixtureId-node", visualFixtureId, "TEST observation", "OBSERVATION", "TEST ONLY",
                                    "CORRELATED_WITH", "Synthetic node", now, 480f, 450f))
                                db.anomalyDao().insert(AnomalyEntity("$visualFixtureId-a", visualFixtureId,
                                    "$visualFixtureId-obs", 1.0, 2.0, 1.0, 100.0, 25f, "[]", "MEDIUM"))
                                db.hypothesisDao().insert(HypothesisEntity("$visualFixtureId-h", visualFixtureId,
                                    "TEST hypothesis", "Synthetic test-only proposal", 1, 0, 0f, "[]", "PENDING"))
                                db.discoveryDao().insert(DiscoveryEntity("$visualFixtureId-d", visualFixtureId,
                                    "TEST discovery", "Synthetic test-only row", "STATISTICAL_ANOMALY",
                                    0f, 0f, 0f, 0f, 0f, 0L, "[]", "[]", "[]", "", "[]", "[]", now))
                            }
                        }
                    }
                    base.evaluate()
                } finally {
                    try {
                        if (seed) clearVisualFixture()
                    } finally {
                        if (wifiWasEnabled) visualShell("svc wifi enable")
                        if (mobileWasEnabled) visualShell("svc data enable")
                    }
                }
            }
        }
    }

    private fun <T> withVisualDatabase(block: (com.synthesis.data.local.SynthesisDatabase) -> T): T {
        val db = AppModule.provideSynthesisDatabase(instrumentation.targetContext.applicationContext)
        return try { block(db) } finally { db.close() }
    }

    private fun clearVisualFixture() {
        withVisualDatabase { db ->
            val sqlite = db.openHelper.writableDatabase
            sqlite.beginTransaction()
            try {
                for (table in listOf("observations", "evidence_nodes", "anomalies", "hypotheses", "discoveries")) {
                    sqlite.execSQL("DELETE FROM $table WHERE investigationId = ?", arrayOf(visualFixtureId))
                }
                sqlite.execSQL("DELETE FROM investigations WHERE id = ?", arrayOf(visualFixtureId))
                sqlite.setTransactionSuccessful()
            } finally { sqlite.endTransaction() }
        }
    }

    private fun waitForInvestigationFixtureTitle(
        surface: String,
        title: String
    ) {
        try {
            ui.waitUntil(timeoutMillis = 8_000) {
                // Node identities from Home are stale after navigation. Query the current tree each time.
                ui.onAllNodesWithText(title, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            ui.onNodeWithText(title, useUnmergedTree = true).assertIsDisplayed()
        } catch (failure: Throwable) {
            // Preserve the actual failed viewport and the test row's presence without treating either as a pass.
            runCatching { capture("investigation-fixture-$surface-failed", waitForComposeIdle = false) }
                .exceptionOrNull()?.let { failure.addSuppressed(it) }
            runCatching {
                val rowExists = withVisualDatabase { db ->
                    db.openHelper.readableDatabase.query(
                        "SELECT 1 FROM investigations WHERE id = ?", arrayOf(visualFixtureId)
                    ).use { it.moveToFirst() }
                }
                File(root, "investigation-fixture-diagnostics.tsv")
                    .appendText("$stage\t$surface\tfixturePresent=$rowExists\n")
            }.exceptionOrNull()?.let { failure.addSuppressed(it) }
            throw failure
        }
    }

    @Test fun investigationRoutesWithLocalRoomFixture() {
        home().performScrollToKey("home_research_overview")
        // The title is rendered by the same localization wrapper on both surfaces.
        val expectedTitle = trNow(visualFixtureTitle)
        // The Home StateFlow starts empty while Room loads the seeded row.
        waitForInvestigationFixtureTitle("home", expectedTitle)
        val card = ui.onNode(
            hasClickAction() and hasAnyDescendant(hasText(expectedTitle)),
            useUnmergedTree = true
        )
        card.performScrollTo().assertIsDisplayed().assertIsEnabled()
        instrumentation.uiAutomation.waitForIdle(300, 3_000)
        capture("home-investigations-populated")
        if (stage == "after") {
            recordErgonomics(
                "home-investigations-populated",
                "home_bottom_navigation",
                "home_nav_label_exoplanets",
                "home_nav_label_observatory",
                "home_nav_label_laboratory",
                "home_nav_label_research"
            )
        }
        card.performTouchInput { click() }
        ui.waitUntil(timeoutMillis = 8_000) {
            if (stage == "after") {
                ui.onAllNodesWithTag("investigation_detail_$visualFixtureId", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            } else {
                ui.onAllNodesWithTag("home_content", useUnmergedTree = true)
                    .fetchSemanticsNodes().isEmpty()
            }
        }
        waitForInvestigationFixtureTitle("detail", expectedTitle)
        capture("investigation-detail")
        val routes = listOf(
            Triple("Evidence Graph", "EVIDENCE GRAPH", "investigation-evidence-graph"),
            Triple("Anomalies", "ANOMALY DETECTION", "investigation-anomalies"),
            Triple("Hypotheses", "IPOTEZE ȘTIINȚIFICE", "investigation-hypotheses"),
            Triple("Discoveries", "DISCOVERIES", "investigation-discoveries")
        )
        for ((key, title, screen) in routes) {
            val label = trNow(key)
            ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(label))
            ui.onNode(hasText(label) and hasClickAction()).assertIsDisplayed().assertIsEnabled()
                .performTouchInput { click() }
            ui.onNodeWithText(trNow(title), useUnmergedTree = true).assertIsDisplayed()
            capture(screen)
            if (focused) {
                ui.onNode(hasContentDescription(trNow("Back")) and hasClickAction())
                    .assertIsDisplayed().performTouchInput { click() }
            } else {
                visualShell("input keyevent 4")
            }
            waitForInvestigationFixtureTitle("return-$screen", expectedTitle)
        }
    }

    @Test fun proPaywallFromHomeWithoutPurchase() {
        home().performScrollToNode(hasTestTag("home_pro_status_card"))
        tap("home_pro_status_card")
        tag("lock_screen_paywall").assertExists()
        capture("pro-paywall")
        tap("paywall_close_button")
        home().assertExists()
    }
}
