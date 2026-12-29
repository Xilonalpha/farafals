# SINTESYS: inventory and Android interaction boundary (lot 2)

Baseline branch pinned to `27ba9e6ef7d0ec87d41974cbacdcd3b2460c2144`. Its instrumentation run [50393750690](https://github.com/Xilonalpha/farafals/actions/runs/50393750690) executed eight tests on each of Android API 29 and 35. UI candidate range `27ba9e6..4aac297` adds four cases to the eight-test suite. Do not treat any candidate case as executed before checking its exact-CI-commit test report.

Reproduce: `./gradlew :app:connectedDebugAndroidTest` against Android API 29 or 35; for only the new tests add `-Pandroid.testInstrumentationRunnerArguments.class=com.synthesis.ReleaseRouteAndOfflineTest`. The real offline test is emulator-only, verifies app-visible lack of an INTERNET-capable default transport, and restores enabled radios in finally. It does not claim coverage of throttling/incomplete/server errors or a live-catalog offline cache. Default network visibility is not an external endpoint check.

The LanguagePickerDialog lives outside the requested directories, in `ui/i18n/AppLanguageManager.kt`. Lot 1 opened/dismissed it; lot 2 selects an explicit language and checks persistence after another Activity recreation. The production list now scrolls on constrained displays. No large-font or every-locale coverage is claimed.

| File | Prior direct UI evidence | Lot 2 scope |
|---|---|---|
| `screens/AdvancedDiscoveryScreen.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/AnomaliesScreen.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/ArSkyCameraScreen.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/ArSkyComponents.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/DeepHuntScreen.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/DiscoveriesScreen.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/EvidenceGraphScreen.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/ExomoonTidalOceanView.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/ExoplanetDashboardScreen.kt` | No dedicated user gesture in lot 1. | Lot 2: dashboard expected to appear and back-stack verified. WebView/graph interaction not asserted. |
| `screens/ExoplanetScreen.kt` | No dedicated user gesture in lot 1. | Lot 2: reached from home, refresh action visible, dashboard entry and back. Refresh not clicked. |
| `screens/FitsHeaderSummaryScreen.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/HomeScreen.kt` | CI lot 1: dialog launches, project launch, Xilon routing. | Lot 2: search, all-category action, no-match reset, Activity recreation, archive and exoplanet navigation. |
| `screens/HypothesesScreen.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/InvestigationDetailScreen.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/JwstTransmissionSpectroscopyView.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/LivePhotometryView.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/NewInvestigationScreen.kt` | CI lot 1: blank and whitespace-only inputs block submit, populated form enables submit, back. | Submission/Room investigation not asserted. |
| `screens/PlatoAsteroseismologyView.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/RechartsDashboardHtmlBuilder.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/SynthesizedResearchScreen.kt` | No dedicated user gesture in lot 1. | Lot 2: filters, search text, empty-state reset and back with network transport disabled on emulator. No save/delete/edit claim. |
| `screens/TelescopeCameraVisionView.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/billing/LockScreenPaywall.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/cosmology/BigBangUniverseScreen.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/cosmology/BlackHoleRelativityScreen.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/terra/TerraFrontierScreen.kt` | No direct interaction verified. | Lot 2: from Home cosmology catalog to Terra; assert default Pipeline selection, switch to Antarctica and return, while emulator is disconnected. No data refresh, scientific formulas or live telemetry validated. |
| `screens/xilon/RealTransitPlannerPanel.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/xilon/RealVettingAndFitsCards.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/xilon/XilonDiscoveryComponents.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `screens/xilon/XilonDiscoveryScreen.kt` | CI lot 1: invalid target text, validation message and back. | Successful live queries, charts, model and exports not asserted. |
| `components/ApiKeysSettingsDialog.kt` | CI lot 1: dialog opens and cancel closes it. | No credentials entered, stored, removed, or sent. |
| `components/exoplanet/AtmosphericTsmEducationalCard.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `components/exoplanet/AtmosphericTsmEnhancedView.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `components/exoplanet/AtmosphericTsmSimulatorDialog.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `components/exoplanet/ExtraterrestrialLifeView.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `components/exoplanet/MastBatchProcessingView.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `components/exoplanet/PeriodicTransitAnalysisCard.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `components/exoplanet/RechartsLightCurveSampleView.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `components/exoplanet/RechartsLightCurveView.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `components/exoplanet/RomanMicrolensingView.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `components/exoplanet/SmartScopeView.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `components/exoplanet/SpaceWeatherMagnetosphereView.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `components/exoplanet/StellarTemplateBaselineCard.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `components/exoplanet/Tic141913165RechartsHtmlBuilder.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `components/exoplanet/Tic141913165RechartsView.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `components/exoplanet/Tic167418703RechartsHtmlBuilder.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `components/exoplanet/Tic167418703RechartsView.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `components/exoplanet/TtvOrbitD3HtmlBuilder.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `components/exoplanet/TtvOrbitD3VisualizerView.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `components/terra/AntarcticaSubglacialDashboard.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
| `components/terra/TerraDiscoveryPipelineDashboard.kt` | No direct interaction verified. | Not directly exercised by these four tests. |
