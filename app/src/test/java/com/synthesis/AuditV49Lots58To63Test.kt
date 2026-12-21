package com.synthesis

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.synthesis.data.billing.PlayBillingService
import com.synthesis.data.billing.PurchasesQueryResult
import com.synthesis.data.billing.SubscriptionManager
import com.synthesis.data.billing.SubscriptionPlan
import com.synthesis.data.local.UserApiKeysStore
import com.synthesis.domain.model.ExoplanetCandidate
import com.synthesis.domain.model.ExoplanetCatalogSource
import com.synthesis.domain.model.TfopwgDisposition
import com.synthesis.domain.model.exoplanet.ClimateRegime
import com.synthesis.domain.model.exoplanet.ShieldingVerdict
import com.synthesis.domain.model.exoplanet.SpectralAnomalyType
import com.synthesis.domain.model.exoplanet.TessSurveyCriteria
import com.synthesis.domain.model.exoplanet.TidalOceanRegime
import com.synthesis.domain.model.exoplanet.TtvCompanionAnalysis
import com.synthesis.domain.model.xilon.ArchivalCatalogStatus
import com.synthesis.domain.model.xilon.ArchivalCrossMatch
import com.synthesis.domain.model.xilon.MastStarProperties
import com.synthesis.domain.model.xilon.Tic141913165ReportData
import com.synthesis.domain.model.xilon.Tic167418703ReportData
import com.synthesis.domain.model.xilon.XilonDetectionResult
import com.synthesis.domain.model.xilon.XilonDiscoveryVerdict
import com.synthesis.engine.exoplanet.EnergyBalanceClimateEngine
import com.synthesis.service.ArExoplanetTarget
import com.synthesis.service.ArSkyTrackerService
import com.synthesis.service.ArTargetCategory
import com.synthesis.service.DeviceSkyOrientation
import com.synthesis.service.SlewRate
import com.synthesis.service.worker.TessSurveyScannerWorker
import com.synthesis.service.worker.TessSurveyWorkManager
import com.synthesis.ui.components.exoplanet.Tic141913165RechartsHtmlBuilder
import com.synthesis.ui.components.exoplanet.Tic167418703RechartsHtmlBuilder
import com.synthesis.ui.components.exoplanet.TtvOrbitD3HtmlBuilder
import com.synthesis.ui.components.exoplanet.buildHtmlFromXilonDetection
import com.synthesis.ui.components.exoplanet.computePhaseXFraction
import com.synthesis.ui.components.exoplanet.computeSchematicOrbitLayout
import com.synthesis.ui.components.exoplanet.shouldDrawMidTransitReference
import com.synthesis.ui.i18n.AppLanguage
import com.synthesis.ui.i18n.AppLanguageManager
import com.synthesis.ui.i18n.SynthesisTranslator
import com.synthesis.ui.screens.RechartsDashboardHtmlBuilder
import com.synthesis.ui.screens.computeCalibratedCameraFov
import com.synthesis.ui.screens.computeRadarBlipCoord
import com.synthesis.ui.screens.dispatchSkyTargetSlew
import com.synthesis.ui.screens.resolveRadarTapTarget
import com.synthesis.viewmodel.exoplanet.ExoplanetSyncBadgeState
import com.synthesis.viewmodel.exoplanet.ExoplanetSyncInfo
import com.synthesis.viewmodel.exoplanet.resolveExoplanetSyncBadge
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale
import kotlin.math.abs

/**
 * Comprehensive regression suite for Audit v49 Lots 58–63 (SYN-567..SYN-610) and Lot 66.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuditV49Lots58To63Test {

    @After
    fun tearDown() {
        AppLanguageManager.systemLocaleOverrideForTest = null
    }

    // ==================== LOT 58 (SYN-567..SYN-572): AR Sky Tracker & Radar ====================

    @Test
    fun syn567_calibratedCameraFovComputesHardwareAngleCropAndFrontCamera() {
        // 36mm full-frame equivalent 24mm focal length ~ 73.7 deg wide vs 70mm tele ~ 28.8 deg
        val wide = computeCalibratedCameraFov(
            sensorWidthMm = 6.4f,
            sensorHeightMm = 4.8f,
            focalLengthMm = 4.5f,
            sensorOrientationDeg = 90,
            scaleX = 1.0f,
            scaleY = 1.0f,
            isFrontFacing = false
        )
        val tele = computeCalibratedCameraFov(
            sensorWidthMm = 6.4f,
            sensorHeightMm = 4.8f,
            focalLengthMm = 12.0f,
            sensorOrientationDeg = 90,
            scaleX = 1.0f,
            scaleY = 1.0f,
            isFrontFacing = false
        )
        val cropped = computeCalibratedCameraFov(
            sensorWidthMm = 6.4f,
            sensorHeightMm = 4.8f,
            focalLengthMm = 4.5f,
            sensorOrientationDeg = 90,
            scaleX = 2.0f,
            scaleY = 1.0f,
            isFrontFacing = false
        )
        val frontMissing = computeCalibratedCameraFov(
            sensorWidthMm = null,
            sensorHeightMm = null,
            focalLengthMm = null,
            sensorOrientationDeg = 270,
            scaleX = 1.0f,
            scaleY = 1.0f,
            isFrontFacing = true
        )

        assertTrue(wide.isCalibratedFromHardware)
        assertTrue("Telephoto lens must yield narrower horizontal FOV than wide lens", tele.fovHorizontalDeg < wide.fovHorizontalDeg)
        assertTrue("Center-crop scaleX=2 must narrow effective horizontal FOV", cropped.fovHorizontalDeg < wide.fovHorizontalDeg)
        assertFalse(frontMissing.isCalibratedFromHardware)
        assertTrue(frontMissing.isFrontFacing)
        assertTrue(frontMissing.calibrationNote.contains("frontal", ignoreCase = true))
    }

    @Test
    fun syn568_syn569_enu3dProjectionNearZenithRollAndHorizonSeparation() {
        // Near-zenith point (Alt=88°, Az=180°) with camera at Alt=85°, Az=0°:
        // Angular separation is only 7°, NOT 180° azimuth jump!
        val zenithDevice = DeviceSkyOrientation(
            compassAzimuthDeg = 0.0,
            altitudePitchDeg = 85.0,
            rollDeg = 0.0
        )
        val nearZenith = ArSkyTrackerService.projectSkyPointToScreen(
            targetAltDeg = 88.0,
            targetAzDeg = 180.0,
            device = zenithDevice,
            cameraFovHorizontalDeg = 60.0,
            cameraFovVerticalDeg = 45.0
        )
        assertTrue("Target 7° away across zenith must remain inside front hemisphere", nearZenith.isInFrontHemisphere)
        assertTrue("Target 7° away across zenith must remain inside 45° vertical FOV", nearZenith.isInsideFov)
        assertEquals(7.0, nearZenith.angularSeparationDeg, 0.25)

        // Roll 90° clockwise rotates an East offset (right at roll=0) onto the screen's vertical axis
        val levelDevice = DeviceSkyOrientation(compassAzimuthDeg = 0.0, altitudePitchDeg = 0.0, rollDeg = 0.0)
        val rolledDevice = DeviceSkyOrientation(compassAzimuthDeg = 0.0, altitudePitchDeg = 0.0, rollDeg = 90.0)
        val eastNoRoll = ArSkyTrackerService.projectSkyPointToScreen(0.0, 10.0, levelDevice)
        val eastRolled90 = ArSkyTrackerService.projectSkyPointToScreen(0.0, 10.0, rolledDevice)
        assertTrue("East offset moves right when unrolled", eastNoRoll.screenX > 0.6f && abs(eastNoRoll.screenY - 0.5f) < 0.05f)
        assertTrue("90° roll rotates horizontal offset vertically", abs(eastRolled90.screenX - 0.5f) < 0.05f && abs(eastRolled90.screenY - 0.5f) > 0.1f)
    }

    @Test
    fun syn570_syn571_syn572_radarSubHorizonTapDistanceAndMountSlewSafetyGate() {
        val center = 60f
        val radius = 56f
        val subHorizon = computeRadarBlipCoord(-5.0, 90.0, radius, center, center)
        val onHorizon = computeRadarBlipCoord(0.0, 90.0, radius, center, center)
        val tooDeep = computeRadarBlipCoord(-12.0, 90.0, radius, center, center)

        assertNotNull(subHorizon)
        assertNotNull(onHorizon)
        assertNull("Targets <= -10 deg must not clutter mini radar", tooDeep)
        assertTrue(subHorizon!!.isSubHorizon)
        assertFalse(onHorizon!!.isSubHorizon)
        assertTrue("Sub-horizon -5° must plot strictly outside 0° horizon ring", subHorizon.xPx > onHorizon.xPx)

        val visibleTarget = ArExoplanetTarget(
            id = "vis",
            name = "TOI-700 d",
            hostStar = "TOI-700",
            constellation = "Dorado",
            raDeg = 97.0,
            decDeg = -65.0,
            distanceLightYears = 101.4,
            planetType = "Pământ",
            isHabitableZone = true,
            transitDurationHours = 3.2,
            discoveryMethod = "Transit",
            hasHorizontalCoords = true,
            altitudeDeg = 32.0,
            azimuthDeg = 145.0,
            isVisibleAboveHorizon = true
        )
        val belowHorizonTarget = visibleTarget.copy(
            id = "sub",
            name = "SubHorizonWorld",
            altitudeDeg = -4.0,
            azimuthDeg = 270.0,
            isVisibleAboveHorizon = false
        )

        val blip = computeRadarBlipCoord(visibleTarget.altitudeDeg, visibleTarget.azimuthDeg, radius, center, center)!!
        val hit = resolveRadarTapTarget(blip.xPx + 2f, blip.yPx - 2f, listOf(visibleTarget), radius, center, center, maxHitDistancePx = 24f)
        val miss = resolveRadarTapTarget(blip.xPx + 45f, blip.yPx, listOf(visibleTarget), radius, center, center, maxHitDistancePx = 24f)
        assertEquals(visibleTarget.id, hit?.id)
        assertNull("Distant tap beyond maxHitDistancePx must not select any target", miss)

        // SYN-572: Below-horizon slew blocks external mount hardware callback while allowing internal preview
        var externalDispatches = 0
        var previewCount = 0
        assertFalse(ArSkyTrackerService.shouldDispatchExternalMountSlew(belowHorizonTarget))
        assertTrue(ArSkyTrackerService.shouldDispatchExternalMountSlew(visibleTarget))

        val blockedMsg = dispatchSkyTargetSlew(
            target = belowHorizonTarget,
            onSlewPreview = { previewCount++ },
            onSlewExternalMount = { _, _, _ -> externalDispatches++ }
        )
        assertEquals(1, previewCount)
        assertEquals(0, externalDispatches)
        assertTrue(blockedMsg.contains("sub orizont", ignoreCase = true))

        dispatchSkyTargetSlew(
            target = visibleTarget,
            onSlewPreview = { previewCount++ },
            onSlewExternalMount = { _, _, _ -> externalDispatches++ }
        )
        assertEquals(2, previewCount)
        assertEquals(1, externalDispatches)
    }

    // ==================== LOT 59 (SYN-573..SYN-582): TSM, Sync Badge, Recharts ====================

    @Test
    fun syn576_syn578_exoplanetSyncBadgeDistinguishesLocalSyncedStaleAndError() {
        val now = 1_750_000_000_000L
        assertEquals(ExoplanetSyncBadgeState.LOCAL, resolveExoplanetSyncBadge(null, now).first)
        assertEquals(ExoplanetSyncBadgeState.LOCAL, resolveExoplanetSyncBadge(ExoplanetSyncInfo(), now).first)

        assertEquals(ExoplanetSyncBadgeState.LOCAL, resolveExoplanetSyncBadge(
            ExoplanetSyncInfo(lastSyncTimeMillis = now - 1000L), now).first)
        assertEquals(ExoplanetSyncBadgeState.LOCAL, resolveExoplanetSyncBadge(
            ExoplanetSyncInfo(lastSyncTimeMillis = now + 1000L, syncSucceeded = true), now).first)

        val synced = resolveExoplanetSyncBadge(
            ExoplanetSyncInfo(lastSyncTimeMillis = now - 30 * 60_000L, formattedLastSync = "16 Dec 10:00", syncSucceeded = true),
            now
        )
        assertEquals(ExoplanetSyncBadgeState.SINCRONIZAT, synced.first)

        val stale = resolveExoplanetSyncBadge(
            ExoplanetSyncInfo(lastSyncTimeMillis = now - 48 * 3_600_000L, formattedLastSync = "14 Dec 10:00", syncSucceeded = true),
            now
        )
        assertEquals(ExoplanetSyncBadgeState.EXPIRAT, stale.first)

        val err = resolveExoplanetSyncBadge(
            ExoplanetSyncInfo(lastSyncTimeMillis = now - 60_000L, formattedLastSync = "16 Dec 10:29", syncSucceeded = false, lastErrorMessage = "HTTP 503"),
            now
        )
        assertEquals(ExoplanetSyncBadgeState.EROARE_SYNC, err.first)
        assertTrue(err.second.contains("HTTP 503"))
    }

    @Test
    fun syn580_syn581_syn582_phaseXFractionPreservesNonUniformSpacing() {
        // Non-uniform timestamps 0, 1, 10: x at 1 must be 0.1f, NOT 0.5f!
        val f0 = computePhaseXFraction(value = 0.0, minValue = 0.0, maxValue = 10.0, fallbackIndex = 0, totalCount = 3)
        val f1 = computePhaseXFraction(value = 1.0, minValue = 0.0, maxValue = 10.0, fallbackIndex = 1, totalCount = 3)
        val f2 = computePhaseXFraction(value = 10.0, minValue = 0.0, maxValue = 10.0, fallbackIndex = 2, totalCount = 3)

        assertEquals(0.0f, f0, 1e-5f)
        assertEquals(0.1f, f1, 1e-5f)
        assertEquals(1.0f, f2, 1e-5f)
    }

    // ==================== LOT 60 (SYN-583..SYN-589): Schematic Orbit & Mid-Transit Line ====================

    @Test
    fun syn583_syn585_schematicOrbitLayoutNeverCrashesOnExtremeTeqOrTightRadius() {
        val hotLayout = computeSchematicOrbitLayout(
            primaryA = 0.02,
            companionA = 0.5,
            companionTeqK = 1400.0,
            maxRadiusPx = 120f
        )
        assertTrue(hotLayout.hzOuterPx <= 120f)
        assertTrue(hotLayout.rCompanionPx <= 120f)

        val tinyCanvas = computeSchematicOrbitLayout(
            primaryA = 0.05,
            companionA = 0.10,
            companionTeqK = 260.0,
            maxRadiusPx = 18f
        )
        assertFalse(tinyCanvas.rPrimaryPx.isNaN())
        assertFalse(tinyCanvas.rCompanionPx.isNaN())
    }

    @Test
    fun syn586_syn589_midTransitReferenceDrawnOnlyWhenZeroWithinPhaseBounds() {
        assertTrue(shouldDrawMidTransitReference(-2.5, 2.5))
        assertTrue(shouldDrawMidTransitReference(0.0, 4.0))
        assertFalse("Mid-transit line at 0.0h must NOT pin left/right when window is [1.0h, 5.0h]", shouldDrawMidTransitReference(1.0, 5.0))
        assertFalse(shouldDrawMidTransitReference(-6.0, -1.0))
    }

    // ==================== LOT 61 (SYN-590..SYN-594): Billing & Trial Anti-Rollback ====================

    @Test
    fun syn590_syn591_noHardcodedFallbackProductsAndPricingPhaseMapping() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val service = PlayBillingService(context)
        assertTrue(
            "Initial PlayBillingService.availableProducts must be empty without fabricated EUR prices",
            service.availableProducts.value.isEmpty()
        )

        val recurringPhase = Triple(
            4_990_000L,
            "4,99 €",
            Triple("EUR", "P1M", Pair(ProductDetails.RecurrenceMode.INFINITE_RECURRING, 0))
        )
        val prepaidPhase = Triple(
            39_990_000L,
            "$39.99",
            Triple("USD", "P1Y", Pair(ProductDetails.RecurrenceMode.NON_RECURRING, 1))
        )
        val trialPhase = Triple(
            0L,
            "Free",
            Triple("USD", "P7D", Pair(ProductDetails.RecurrenceMode.FINITE_RECURRING, 1))
        )

        val monthly = PlayBillingService.mapPricingPhaseContract(
            productId = PlayBillingService.SKU_MONTHLY,
            title = "Monthly",
            description = "Monthly",
            phases = listOf(trialPhase, recurringPhase)
        )
        val prepaidYearly = PlayBillingService.mapPricingPhaseContract(
            productId = PlayBillingService.SKU_YEARLY,
            title = "Yearly",
            description = "Yearly",
            phases = listOf(prepaidPhase)
        )
        val blankOffer = PlayBillingService.mapPricingPhaseContract(
            productId = PlayBillingService.SKU_MONTHLY,
            title = "Broken",
            description = "Broken",
            phases = emptyList()
        )

        assertNotNull(monthly)
        assertTrue(monthly!!.isLoadedFromPlay)
        assertTrue(monthly.hasFreeTrial)
        assertEquals("7 zile", monthly.freeTrialDurationLabel)
        assertTrue(monthly.billingPeriod.contains("Reînnoire automată"))

        assertNotNull(prepaidYearly)
        assertFalse(prepaidYearly!!.hasFreeTrial)
        assertTrue(prepaidYearly.billingPeriod.contains("Preplătit"))
        assertNull(blankOffer)
    }

    @Test
    fun syn592_syn594_unacknowledgedPurchaseRejectedAndClockRollbackCannotExtendTrial() {
        val context: Context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("synthesis_billing_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        val subManager = SubscriptionManager(context, PlayBillingService(context))

        // SYN-592: Unacknowledged purchase must NOT grant Pro entitlement
        val unackPurchase = Purchase(
            """{"orderId":"GPA.9999","packageName":"com.synthesis","productIds":["${PlayBillingService.SKU_MONTHLY}"],"productId":"${PlayBillingService.SKU_MONTHLY}","purchaseTime":1700000000000,"purchaseState":0,"purchaseToken":"tok_unack","acknowledged":false}""",
            "sig"
        )
        val (unackActive, unackMsg) = subManager.applyPurchasesQueryResult(
            PurchasesQueryResult.Success(listOf(unackPurchase)),
            nowMs = System.currentTimeMillis()
        )
        assertFalse("Unacknowledged Play purchase must not unlock Pro", unackActive)
        assertFalse(subManager.isPro.value)
        assertTrue(unackMsg.contains("acknowledgment", ignoreCase = true))

        // Verify acknowledged purchase unlocks exact plan
        val ackPurchase = Purchase(
            """{"orderId":"GPA.1111","packageName":"com.synthesis","productIds":["${PlayBillingService.SKU_YEARLY}"],"productId":"${PlayBillingService.SKU_YEARLY}","purchaseTime":1700000000000,"purchaseState":0,"purchaseToken":"tok_ack","acknowledged":true}""",
            "sig"
        )
        val (ackActive, _) = subManager.applyPurchasesQueryResult(
            PurchasesQueryResult.Success(listOf(ackPurchase)),
            nowMs = System.currentTimeMillis()
        )
        assertTrue(ackActive)
        assertEquals(SubscriptionPlan.YEARLY, subManager.activePlan.value)

        // Reset to test free trial clock-rollback protection (SYN-594)
        context.getSharedPreferences("synthesis_billing_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        val trialManager = SubscriptionManager(context, PlayBillingService(context))
        val t0 = System.currentTimeMillis()
        val tPlus6Days = t0 + 6L * 86_400_000L
        trialManager.tickUsage(nowWallMs = tPlus6Days, nowElapsedRealtimeMs = 10_000L)
        val remainingBeforeRollback = trialManager.remainingTrialSeconds.value
        assertTrue("After 6 days ~1 day should remain", remainingBeforeRollback in 0L..90_000L)

        // Roll wall clock backward by 10 days: monotonic high-watermark & elapsedRealtime must block extension
        val tRolledBack = t0 - 10L * 86_400_000L
        trialManager.tickUsage(nowWallMs = tRolledBack, nowElapsedRealtimeMs = 20_000L)
        assertTrue(
            "Wall-clock rollback must never increase remaining trial seconds",
            trialManager.remainingTrialSeconds.value <= remainingBeforeRollback
        )
    }

    // ==================== LOT 62 (SYN-595..SYN-601): WorkManager, Keystore, Locale ====================

    @Test
    fun syn595_syn596_workManagerInitRespectsUserDisableAndCustomCriteriaAcrossRestarts() {
        val context: Context = ApplicationProvider.getApplicationContext()
        runCatching {
            if (!WorkManager.isInitialized()) {
                WorkManager.initialize(context, Configuration.Builder().build())
            }
        }
        val prefs = context.getSharedPreferences(TessSurveyScannerWorker.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val manager = TessSurveyWorkManager()
        // First install must remain disabled until explicit opt-in
        manager.initializePeriodicSurveyIfEnabled(context, repeatHours = 6)
        assertFalse(prefs.getBoolean(TessSurveyScannerWorker.KEY_IS_PERIODIC_ENABLED, false))
        manager.schedulePeriodicSurvey(context, repeatHours = 6)
        assertTrue(prefs.getBoolean(TessSurveyScannerWorker.KEY_IS_PERIODIC_ENABLED, false))

        // User saves custom criteria and then disables periodic scout
        val customCriteria = TessSurveyCriteria(maxTmag = 9.5, minSnr = 12.0, minDepthPpm = 900.0, dwarfStarsOnly = false, scanBatchSize = 15)
        manager.saveCriteria(context, customCriteria)
        manager.cancelPeriodicSurvey(context)
        assertFalse(prefs.getBoolean(TessSurveyScannerWorker.KEY_IS_PERIODIC_ENABLED, true))

        // App restart calls initializePeriodicSurveyIfEnabled -> MUST keep disabled & preserve custom criteria!
        manager.initializePeriodicSurveyIfEnabled(context, repeatHours = 6)
        assertFalse(
            "Restarting app must NOT re-enable user-disabled periodic scout",
            prefs.getBoolean(TessSurveyScannerWorker.KEY_IS_PERIODIC_ENABLED, true)
        )
        val loadedAfterDisable = manager.loadCriteria(context)
        assertEquals(9.5, loadedAfterDisable.maxTmag, 0.01)
        assertEquals(12.0, loadedAfterDisable.minSnr, 0.01)
        assertEquals(15, loadedAfterDisable.scanBatchSize)

        // If user re-enables with custom criteria and restarts app -> criteria stay intact
        manager.schedulePeriodicSurvey(context, repeatHours = 6, criteria = customCriteria)
        manager.initializePeriodicSurveyIfEnabled(context, repeatHours = 6)
        assertTrue(prefs.getBoolean(TessSurveyScannerWorker.KEY_IS_PERIODIC_ENABLED, false))
        assertEquals(9.5, manager.loadCriteria(context).maxTmag, 0.01)
        WorkManager.getInstance(context).cancelAllWork()
    }

    @Test
    fun syn599_syn600_userApiKeysStoreReturnsCommitResult() {
        val context: Context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(UserApiKeysStore.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        val store = UserApiKeysStore(context, TestApiKeyCipher())

        val savedOk = store.saveKeys("gsk_test_key_1234", "", "nasa_user_token_5678")
        assertTrue(savedOk)
        assertTrue(store.isGroqConfigured())
        assertTrue(store.isNasaConfigured())
        assertFalse(store.isMistralConfigured())

        val clearedOk = store.clearAllKeys()
        assertTrue(clearedOk)
        assertEquals(0, store.keysState.value.configuredCount)
    }

    @Test
    fun syn601_systemLanguageResolutionDoesNotMutateGlobalDefaultLocale() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val initialJvmDefault = Locale.getDefault()
        AppLanguageManager.systemLocaleOverrideForTest = Locale.ENGLISH

        AppLanguageManager.setLanguage(context, AppLanguage.ROMANIAN)
        assertEquals(AppLanguage.ROMANIAN, AppLanguageManager.getCurrentEffectiveLanguage())
        assertEquals(
            "AppLanguage.SYSTEM must resolve to OS English even while Romanian is active",
            AppLanguage.ENGLISH,
            AppLanguageManager.resolveEffective(AppLanguage.SYSTEM, context)
        )

        AppLanguageManager.setLanguage(context, AppLanguage.ITALIAN)
        AppLanguageManager.wrapContext(context)
        assertEquals("wrapContext must not mutate global JVM default locale", initialJvmDefault, Locale.getDefault())
        assertEquals("1.50", String.format(Locale.ROOT, "%.2f", 1.5))

        AppLanguageManager.setLanguage(context, AppLanguage.SYSTEM)
        assertEquals(AppLanguage.ENGLISH, AppLanguageManager.getCurrentEffectiveLanguage())
    }

    // ==================== LOT 63 (SYN-604..SYN-609): i18n Integrity ====================

    @Test
    fun syn604_syn605_syn606_syn607_syn608_syn609_translatorLookupCollisionsAnnotatedAndProtectedSpans() {
        // SYN-604: Reverse lookup works from Italian and German source strings too
        val fromItalian = SynthesisTranslator.translate("Esopianeti", AppLanguage.ENGLISH)
        val fromGerman = SynthesisTranslator.translate("Observatorium", AppLanguage.ROMANIAN)
        assertEquals("Exoplanets", fromItalian)
        assertEquals("Observator", fromGerman)

        // SYN-605: Zero semantic collisions across translation tables
        val collisions = SynthesisTranslator.detectSemanticCollisions()
        assertTrue("Expected zero translation semantic collisions, found: $collisions", collisions.isEmpty())

        // SYN-606: AnnotatedString translation preserves SpanStyles and URL/NO_TRANSLATE StringAnnotations
        val annotated = AnnotatedString.Builder().apply {
            withStyle(SpanStyle(color = Color.Cyan, fontWeight = FontWeight.Bold)) {
                append("Exoplanete")
            }
            append(" ")
            pushStringAnnotation("URL", "https://exoplanetarchive.ipac.caltech.edu")
            append("https://exoplanetarchive.ipac.caltech.edu")
            pop()
        }.toAnnotatedString()

        val translatedAnnotated = SynthesisTranslator.translateAnnotated(annotated, AppLanguage.ENGLISH)
        assertTrue(translatedAnnotated.text.startsWith("Exoplanets"))
        assertTrue(translatedAnnotated.text.contains("https://exoplanetarchive.ipac.caltech.edu"))
        assertTrue("SpanStyles must remain attached after translation", translatedAnnotated.spanStyles.isNotEmpty())
        val urls = translatedAnnotated.getStringAnnotations("URL", 0, translatedAnnotated.length)
        assertEquals(1, urls.size)
        assertEquals("https://exoplanetarchive.ipac.caltech.edu", urls.first().item)

        // SYN-607: Protected quoted identifiers, catalog IDs, dates & URLs are never mangled by glossary
        val dynamicLine = """Observator analysis on TIC 141913165 (2025-05-12) for "Curbă de lumină" at https://mast.stsci.edu/api"""
        val translatedDynamic = SynthesisTranslator.translate(dynamicLine, AppLanguage.ENGLISH)
        assertTrue(translatedDynamic.contains("Observatory"))
        assertTrue("Quoted phrase must remain verbatim", translatedDynamic.contains(""""Curbă de lumină""""))
        assertTrue(translatedDynamic.contains("TIC 141913165"))
        assertTrue(translatedDynamic.contains("2025-05-12"))
        assertTrue(translatedDynamic.contains("https://mast.stsci.edu/api"))

        // allowGlossaryFallback = false skips free-form phrase substitution
        val strictLine = SynthesisTranslator.translate("Observator XYZ custom line", AppLanguage.ENGLISH, allowGlossaryFallback = false)
        assertEquals("Observator XYZ custom line", strictLine)

        // SYN-608 & SYN-609: Relabeled UI copy translates accurately across languages
        assertEquals("TELESCOPE ARCHIVES", SynthesisTranslator.translate("ARHIVE TELESCOAPE", AppLanguage.ENGLISH))
        assertEquals("Prepare ETD/AAVSO Report", SynthesisTranslator.translate("Pregătește raport ETD/AAVSO", AppLanguage.ENGLISH))
        assertEquals("Prepara report ETD/AAVSO", SynthesisTranslator.translate("Pregătește raport ETD/AAVSO", AppLanguage.ITALIAN))
        assertEquals("CONFIGURED", SynthesisTranslator.translate("CONFIGURATĂ", AppLanguage.ENGLISH))
    }

    // ==================== LOT 66: EnergyBalanceClimateEngine ====================

    @Test
    fun lot66_climateEngineZeroPressureHasZeroGreenhouseAndRejectsInvalidInputs() {
        val climate = EnergyBalanceClimateEngine()

        // Zero-pressure vacuum body must NOT invent a forced 5 K greenhouse floor
        val airless = climate.simulateClimate(
            planetName = "Airless Rock",
            stellarInsolationSolar = 1.0,
            co2LevelBar = 0.0,
            surfacePressureBar = 0.0
        )
        assertEquals("Zero surface pressure must produce 0.0 K greenhouse warming", 0.0, airless.greenhouseWarmingK, 1e-9)

        // Reject co2LevelBar > surfacePressureBar
        try {
            climate.simulateClimate("Invalid Gas", 1.0, co2LevelBar = 2.0, surfacePressureBar = 1.0)
            fail("Expected IllegalArgumentException when co2LevelBar > surfacePressureBar")
        } catch (_: IllegalArgumentException) {
            // Expected
        }

        // Reject albedo out of [0, 1]
        try {
            climate.simulateClimate("Invalid Albedo", 1.0, co2LevelBar = 0.0004, surfacePressureBar = 1.0, baseOceanAlbedo = 1.2)
            fail("Expected IllegalArgumentException when baseOceanAlbedo > 1.0")
        } catch (_: IllegalArgumentException) {
            // Expected
        }

        // Earth benchmark remains realistic & convergent
        val earth = climate.simulateClimate("Earth", 1.0, co2LevelBar = 0.0004, surfacePressureBar = 1.0)
        assertTrue(earth.converged)
        assertTrue("Earth greenhouse warming (~33K) must stay physical: got ${earth.greenhouseWarmingK}", earth.greenhouseWarmingK in 20.0..45.0)
        assertEquals(ClimateRegime.TEMPERATE_EARTH_LIKE, earth.climateRegime)
    }

    // ==================== LOT 67 (Complete 4-Language i18n Coverage) ====================

    @Test
    fun lot67_emojiVariationSelectorsAndAllEightTranslationTablesHaveZeroCollisions() {
        val collisions = SynthesisTranslator.detectSemanticCollisions()
        assertTrue("All 8 translation tables must have zero semantic collisions, found: $collisions", collisions.isEmpty())

        // Emojis with U+FE0F variation selector (e.g. ⚠️, 👁️, 🛰️) and newer emojis (e.g. 🧊) strip cleanly
        val langs = listOf(AppLanguage.ENGLISH, AppLanguage.ROMANIAN, AppLanguage.ITALIAN, AppLanguage.GERMAN)
        val samples = listOf(
            "👁️ Afișează",
            "⚠️ EROARE CONEXIUNE",
            "🧊 Lume Oceanică / Bogată în Volatile"
        )
        for (sample in samples) {
            for (lang in langs) {
                val translated = SynthesisTranslator.translate(sample, lang)
                if (lang != AppLanguage.ROMANIAN) {
                    assertNotEquals("Sample '$sample' must translate to $lang", sample, translated)
                }
            }
        }
    }

    @Test
    fun lot67_enumsDialogsAndContentDescriptionsTranslateAcrossAllFourLanguages() {
        val enumTexts = listOf(
            ArTargetCategory.ALL.labelRo,
            ArTargetCategory.HABITABLE.labelRo,
            ArTargetCategory.VISIBLE_NOW.labelRo,
            TidalOceanRegime.SUSTAINED_SUB_SURFACE_OCEAN.title,
            TidalOceanRegime.SUSTAINED_SUB_SURFACE_OCEAN.description,
            ShieldingVerdict.MODELED_LOW_EROSION_RISK.title,
            SpectralAnomalyType.TEMPORAL_ATMOSPHERIC_VARIABILITY.displayName,
            SlewRate.CENTER_8X.label,
            SlewRate.MAX_SLEW.label
        )
        val staticAndDialogSamples = listOf(
            "GHID ȘTIINȚIFIC: CUM FUNCȚIONEAZĂ TSM?",
            "Cheie API Groq",
            "Ascunde cheia",
            "Arată cheia",
            "CANDIDAȚI NOI",
            "VETTING PDF",
            "Înapoi",
            "Chei API",
            "Închide"
        )

        val allTargets = listOf(AppLanguage.ENGLISH, AppLanguage.ITALIAN, AppLanguage.GERMAN)
        for (raw in enumTexts + staticAndDialogSamples) {
            for (lang in allTargets) {
                val tr = SynthesisTranslator.translate(raw, lang)
                assertTrue("Translation for '$raw' in $lang must be non-blank", tr.isNotBlank())
                assertNotEquals("Translation for '$raw' in $lang should differ from source '$raw'", raw, tr)
            }
            assertTrue("Romanian lookup for '$raw' must stay non-blank", SynthesisTranslator.translate(raw, AppLanguage.ROMANIAN).isNotBlank())
        }
        assertEquals("Chei API", SynthesisTranslator.translate("API Keys", AppLanguage.ROMANIAN))
        assertEquals("Chiavi API", SynthesisTranslator.translate("API Keys", AppLanguage.ITALIAN))
        assertEquals("API-Schlüssel", SynthesisTranslator.translate("API Keys", AppLanguage.GERMAN))
    }

    @Test
    fun lot67_dynamicInterpolatedStringsAndToastsTranslateAcrossAllFourLanguages() {
        val combinedYearlySubtitle =
            "Echivalentul a 3,33 € / lună. Include 7 zile probă gratuită prin Google Play pentru conturile eligibile."
        assertTrue(SynthesisTranslator.translate(combinedYearlySubtitle, AppLanguage.ENGLISH).contains("Equivalent to 3,33 € / month. Includes"))
        assertTrue(SynthesisTranslator.translate(combinedYearlySubtitle, AppLanguage.ITALIAN).contains("Equivalente a 3,33 € / mese. Include"))
        assertTrue(SynthesisTranslator.translate(combinedYearlySubtitle, AppLanguage.GERMAN).contains("Entspricht 3,33 € / Monat. Enthält"))

        val teffLine = "Host Star Teff: 5800 K (G-type star (Sun-like))"
        assertTrue(SynthesisTranslator.translate(teffLine, AppLanguage.ROMANIAN).contains("stea tip G (solară)"))
        assertTrue(SynthesisTranslator.translate(teffLine, AppLanguage.ITALIAN).contains("stella di tipo G (solare)"))
        assertTrue(SynthesisTranslator.translate(teffLine, AppLanguage.GERMAN).contains("Stern Typ G (sonnenähnlich)"))

        val goToLine = "GoTo TOI-700 d: Dreapta 15° • Alt 32°"
        assertEquals("GoTo TOI-700 d: Right 15° • Alt 32°", SynthesisTranslator.translate(goToLine, AppLanguage.ENGLISH))
        assertEquals("GoTo TOI-700 d: Destra 15° • Alt 32°", SynthesisTranslator.translate(goToLine, AppLanguage.ITALIAN))
        assertEquals("GoTo TOI-700 d: Rechts 15° • Alt 32°", SynthesisTranslator.translate(goToLine, AppLanguage.GERMAN))

        val smartScopeLine = "Poziție montură măsurată: RA N/A (necitit) • Dec N/A (necitit)"
        assertTrue(SynthesisTranslator.translate(smartScopeLine, AppLanguage.ENGLISH).contains("Measured Mount Position: RA N/A (unread)"))
        assertTrue(SynthesisTranslator.translate(smartScopeLine, AppLanguage.ITALIAN).contains("Posizione montatura misurata: RA N/D (non letto)"))
        assertTrue(SynthesisTranslator.translate(smartScopeLine, AppLanguage.GERMAN).contains("Gemessene Montierungsposition: RA N/V (ungelesen)"))

        val deepHuntLine = "• Cadență Scanare: 20 stele per ciclu de fundal"
        assertEquals("• Scan Cadence: 20 stars per background cycle", SynthesisTranslator.translate(deepHuntLine, AppLanguage.ENGLISH))

        val xilonSavedToast = "Descoperirea TIC 141913165 a fost salvată în Room DB!"
        assertEquals("Discovery TIC 141913165 saved to Room DB!", SynthesisTranslator.translate(xilonSavedToast, AppLanguage.ENGLISH))
        assertEquals("Scoperta TIC 141913165 salvata in Room DB!", SynthesisTranslator.translate(xilonSavedToast, AppLanguage.ITALIAN))
        assertEquals("Entdeckung TIC 141913165 in Room DB gespeichert!", SynthesisTranslator.translate(xilonSavedToast, AppLanguage.GERMAN))

        val cosmoLookback = "Lookback: 7.45 Gyr"
        assertEquals("Rückblickzeit: 7.45 Gyr", SynthesisTranslator.translate(cosmoLookback, AppLanguage.GERMAN))

        val terraMarine = "TELEMETRIE MARINĂ DE SUPRAFAȚĂ (LIVE)"
        assertEquals("SURFACE MARINE TELEMETRY (LIVE)", SynthesisTranslator.translate(terraMarine, AppLanguage.ENGLISH))
        assertEquals("OBERFLÄCHEN-MEERESTELEMETRIE (LIVE)", SynthesisTranslator.translate(terraMarine, AppLanguage.GERMAN))
    }

    @Test
    fun lot67_allFiveHtmlChartBuildersLocalizeForEnRoItDe() {
        val candidate = ExoplanetCandidate(
            toiId = "TOI-700.04",
            ticId = "150428135",
            disposition = TfopwgDisposition.CONFIRMED,
            catalogSource = ExoplanetCatalogSource.CONFIRMED,
            orbitalPeriodDays = 27.8,
            transitDurationHours = 3.2,
            transitDepthPpm = 620.0,
            planetRadiusEarth = 0.95,
            planetMassEarth = 0.85,
            insolationEarthFlux = 1.27,
            equilibriumTempK = 273.0,
            stellarTessMagnitude = 12.0,
            stellarDistancePc = 31.1,
            stellarEffTempK = 3480.0,
            stellarRadiusSun = 0.42,
            createdDate = "2023-01-10",
            lastUpdated = "2024-01-10",
            worthInvestigatingScore = 0.92f,
            earthSimilarityIndex = 0.88f,
            isInHabitableZone = true,
            anomalyType = null,
            discoveryMethod = "Transit"
        )
        val ttv = TtvCompanionAnalysis(
            primaryCandidateName = "TOI-700 d",
            primaryPeriodDays = 37.42,
            primaryRadiusEarth = 1.07,
            ttvAmplitudeMinutes = 8.5,
            superPeriodDays = 420.0,
            estimatedCompanionPeriodDays = 74.84,
            estimatedCompanionMassEarth = 2.1,
            resonanceRatio = "2:1 MMR",
            companionSemiMajorAxisAu = 0.26,
            companionEquilibriumTempK = 215.0,
            isCompanionInHabitableZone = true,
            confidenceSigma = 3.4,
            observedTransits = emptyList()
        )
        val xilon = XilonDetectionResult(
            star = MastStarProperties("150428135", 12.0, 3480.0, 0.42, 0.41, 31.1, 97.1, -65.3, 0.02),
            sector = "Sector 61",
            tceName = "TCE-1",
            photometricCadencesAnalyzed = 18000,
            transitDepthPpm = 620.0,
            transitDurationHours = 3.2,
            orbitalPeriodDays = 27.8,
            signalToNoiseRatio = 9.4,
            oddEvenTransitDeltaSigma = 0.8,
            secondaryEclipseDepthPpm = 0.0,
            derivedPlanetRadiusEarth = 0.95,
            derivedSemiMajorAxisAu = 0.13,
            derivedEquilibriumTempK = 273.0,
            isHabitableZone = true,
            verdict = XilonDiscoveryVerdict.HABITABLE_ZONE_CANDIDATE,
            verdictTitle = "Habitable Candidate",
            verdictSummary = "Strong signal",
            archivalCrossMatch = ArchivalCrossMatch(
                status = ArchivalCatalogStatus.CONFIRMED_PLANET_VALIDATION,
                canonicalName = "TOI-700 e",
                officialDisposition = "CONFIRMED",
                discoveryYear = 2023,
                discoveryFacility = "TESS",
                literaturePeriodDays = 27.8,
                literatureDurationHours = 3.2,
                literatureDepthPpm = 620.0,
                literatureRadiusEarth = 0.95,
                isBenchmarkTarget = true
            ),
            lightCurveSample = emptyList(),
            analysisLog = listOf("Loaded raw MAST flux")
        )

        val expectedTitle = mapOf(
            AppLanguage.ENGLISH to Pair("Exoplanet Dashboard", "light curve"),
            AppLanguage.ROMANIAN to Pair("Tablou Exoplanete", "Curbă"),
            AppLanguage.ITALIAN to Pair("Dashboard Esopianeti", "CURVA DI LUCE"),
            AppLanguage.GERMAN to Pair("Exoplaneten-Dashboard", "LICHTKURVE")
        )

        for ((lang, tokens) in expectedTitle) {
            val dash = RechartsDashboardHtmlBuilder.buildHtml(listOf(candidate), language = lang)
            val ttvHtml = TtvOrbitD3HtmlBuilder.buildHtml(ttv, language = lang)
            val tic141 = Tic141913165RechartsHtmlBuilder.buildHtml(Tic141913165ReportData.DEFAULT, language = lang)
            val tic167 = Tic167418703RechartsHtmlBuilder.buildHtml(Tic167418703ReportData.DEFAULT, language = lang)
            val xilonHtml = buildHtmlFromXilonDetection(xilon, dipScanReport = null, language = lang)

            assertTrue("RechartsDashboardHtmlBuilder missing <html lang=\"${lang.code}\">", dash.contains("<html lang=\"${lang.code}\">"))
            assertTrue("RechartsDashboardHtmlBuilder missing token '${tokens.first}' in $lang", dash.contains(tokens.first, ignoreCase = true))
            assertTrue("TtvOrbitD3HtmlBuilder missing <html lang=\"${lang.code}\">", ttvHtml.contains("<html lang=\"${lang.code}\">"))
            assertTrue("Tic141913165RechartsHtmlBuilder missing <html lang=\"${lang.code}\">", tic141.contains("<html lang=\"${lang.code}\">"))
            assertTrue("Tic167418703RechartsHtmlBuilder missing <html lang=\"${lang.code}\">", tic167.contains("<html lang=\"${lang.code}\">"))
            assertTrue("buildHtmlFromXilonDetection missing '${tokens.second}' in $lang", xilonHtml.contains(tokens.second, ignoreCase = true))
        }
    }
}
