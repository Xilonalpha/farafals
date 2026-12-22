package com.synthesis

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.synthesis.domain.model.ExoplanetCandidate
import com.synthesis.domain.model.ExoplanetCatalogSource
import com.synthesis.domain.model.TfopwgDisposition
import com.synthesis.ui.i18n.AppLanguage
import com.synthesis.ui.i18n.LocalAppLanguage
import com.synthesis.ui.i18n.SynthesisTranslator
import com.synthesis.ui.screens.ExoplanetCandidateCard
import com.synthesis.ui.screens.archiveCardIdentifiers
import com.synthesis.ui.screens.archiveCardSourceLabel
import com.synthesis.ui.theme.SynthesisTheme
import com.synthesis.viewmodel.exoplanet.ExoplanetFilter
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class ArchiveRecordLayoutTest {
    @get:Rule val ui = createComposeRule()

    private val confirmed = ExoplanetCandidate(
        toiId = "TOI-5171.01", ticId = "110996418",
        disposition = TfopwgDisposition.CONFIRMED,
        catalogSource = ExoplanetCatalogSource.CONFIRMED,
        orbitalPeriodDays = 1.8555, transitDurationHours = 2.4, transitDepthPpm = 11300.0,
        planetRadiusEarth = 9.2, planetMassEarth = null, insolationEarthFlux = null,
        equilibriumTempK = 950.0, stellarTessMagnitude = 11.5,
        stellarDistancePc = null, stellarEffTempK = null, stellarRadiusSun = null,
        createdDate = null, lastUpdated = null, worthInvestigatingScore = 0f,
        earthSimilarityIndex = null, isInHabitableZone = false, anomalyType = null,
        discoveryMethod = "Transit", officialToiId = "TOI-5171.01", archiveTable = "pscomppars",
        archiveRetrievedAtMillis = 1760000000000L, archiveObjectKey = "fixture-confirmed"
    )
    private val tic = confirmed.copy(
        toiId = "TIC 110996418", officialToiId = "TOI-5171.01",
        disposition = TfopwgDisposition.UNKNOWN,
        catalogSource = ExoplanetCatalogSource.PURE_TIC_CATALOG,
        archiveTable = null, archiveRetrievedAtMillis = null, archiveObjectKey = "fixture-tic"
    )

    private data class Case(val screenWidthDp: Int, val font: Float,
                            val language: AppLanguage, val candidate: ExoplanetCandidate)

    @Test fun allCardsKeepFullTitleWidthAndWrapBadgesAtEveryConstraint() {
        val languages = listOf(AppLanguage.ENGLISH, AppLanguage.ROMANIAN, AppLanguage.ITALIAN, AppLanguage.GERMAN)
        val cases = buildList {
            for (width in listOf(320,360,393,412,480,600))
                for (font in listOf(1f,2f))
                    for (language in languages)
                        for (row in listOf(confirmed,tic)) add(Case(width,font,language,row))
            for (font in listOf(1.3f,1.5f))
                for (language in languages)
                    for (row in listOf(confirmed,tic)) add(Case(320,font,language,row))
        }
        val state = mutableStateOf(cases.first())
        ui.setContent {
            val current = state.value
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalAppLanguage provides current.language,
                LocalDensity provides Density(baseDensity.density, current.font)
            ) {
                SynthesisTheme {
                    // Constrain the actual Compose card to the catalog screen's
                    // width minus the 16 dp side gutters on both pages. A
                    // scrollable host allows measuring larger cards on a smaller
                    // instrumented phone without claiming a physical orientation.
                    Box(Modifier.horizontalScroll(rememberScrollState())) {
                        Column(Modifier.width((current.screenWidthDp-32).dp)
                            .verticalScroll(rememberScrollState())) {
                            ExoplanetCandidateCard(current.candidate)
                        }
                    }
                }
            }
        }
        fun node(tag: String) = ui.onNodeWithTag(tag, useUnmergedTree = true)
        fun textLayout(tag: String): TextLayoutResult {
            val result = mutableListOf<TextLayoutResult>()
            node(tag).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(result) }
            return result.single()
        }
        for (case in cases) {
            ui.runOnIdle { state.value = case }
            ui.waitForIdle()
            val title = node("archive_record_title").getUnclippedBoundsInRoot()
            val card = node("archive_record_card").getUnclippedBoundsInRoot()
            val badges = node("archive_record_badges").getUnclippedBoundsInRoot()
            val identifiers = node("archive_record_identifiers").getUnclippedBoundsInRoot()
            assertTrue("$case title width squeezed: $title vs $card",
                abs(((title.right - title.left) - ((card.right - card.left) - 24.dp)).value) <= 1f)
            assertTrue("$case badges encroach on title", badges.top >= identifiers.bottom && identifiers.top >= title.bottom)
            for (tag in listOf("archive_record_title","archive_record_identifiers",
                "archive_record_provenance","archive_record_disposition")) {
                val b = node(tag).getUnclippedBoundsInRoot()
                val layout = textLayout(tag)
                assertFalse("$case $tag clipped: size=${layout.size}, paragraph=${layout.multiParagraph.width}x${layout.multiParagraph.height}, lines=${layout.lineCount}, bounds=$b", layout.hasVisualOverflow)
                assertTrue("$case $tag extends outside card", b.left >= card.left-1.dp && b.right <= card.right+1.dp)
            }
            assertEquals(case.candidate.toiId, textLayout("archive_record_title").layoutInput.text.text)
            val group = node("archive_record_badges").getUnclippedBoundsInRoot()
            val metrics = node("archive_record_metrics").getUnclippedBoundsInRoot()
            val actions = node("archive_record_actions").getUnclippedBoundsInRoot()
            assertTrue("$case metrics/actions overlap", metrics.top >= group.bottom && actions.top >= metrics.bottom)
            if (case.candidate == confirmed) {
                val status = SynthesisTranslator.translate("CONFIRMED", case.language)
                assertEquals(status,textLayout("archive_record_disposition").layoutInput.text.text)
                assertFalse("$case duplicate status in provenance",
                    textLayout("archive_record_provenance").layoutInput.text.text.contains(status, ignoreCase=true))
            }
        }
    }

    @Test fun presentationDoesNotDuplicateIdentifiersOrChangeAllFilterScope() {
        assertEquals(listOf("TIC 110996418"),archiveCardIdentifiers(confirmed))
        assertEquals(listOf("TOI-5171.01"),archiveCardIdentifiers(tic))
        assertNull(archiveCardSourceLabel(confirmed))
        assertEquals("Benchmark", archiveCardSourceLabel(confirmed.copy(catalogSource=ExoplanetCatalogSource.CONFIRMED_BENCHMARK)))
        assertEquals("Toate înregistrările", SynthesisTranslator.translate(ExoplanetFilter.ALL.title,AppLanguage.ROMANIAN))
        assertEquals("All records",ExoplanetFilter.ALL.title)
    }
}
