package com.synthesis

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.synthesis.data.repository.exoplanet.ExoplanetCatalogRepository.CatalogRefreshPhase
import com.synthesis.data.repository.exoplanet.ExoplanetCatalogRepository.CatalogRefreshProgress
import com.synthesis.ui.screens.ArchiveRefreshStatus
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ArchiveRefreshStatusTest {
    @get:Rule val ui = createComposeRule()

    @Test fun liveSyncShowsVerifiedProgressAndFailedTableWithoutClaimingSuccess() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val active = mutableStateOf(true)
        val stage = CatalogRefreshProgress(phase = CatalogRefreshPhase.FETCHING, table = "pscomppars",
            fetchedRows = 1, expectedRows = 6, completedTables = 0)
        ui.setContent {
            Column {
                ArchiveRefreshStatus(ctx, active.value, stage.takeIf { active.value },
                    stage.takeUnless { active.value }, "HTTP 503".takeUnless { active.value }, "Last verified cache")
            }
        }
        ui.onNodeWithTag("archive_refresh_phase").assertIsDisplayed().assertTextContains("pscomppars", substring = true)
        ui.onNodeWithTag("archive_refresh_row_counts").assertTextContains("1 / 6", substring = true)
        ui.onNodeWithTag("archive_refresh_failure").assertDoesNotExist()
        ui.runOnIdle { active.value = false }
        ui.onNodeWithTag("archive_refresh_phase").assertDoesNotExist()
        ui.onNodeWithTag("archive_refresh_failure").assertIsDisplayed()
            .assertTextContains("pscomppars", substring = true).assertTextContains("HTTP 503", substring = true)
    }
}
