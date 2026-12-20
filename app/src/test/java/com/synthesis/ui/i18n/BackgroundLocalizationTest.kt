package com.synthesis.ui.i18n

import android.app.Application
import android.content.res.Configuration
import com.synthesis.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class BackgroundLocalizationTest {

    @Test
    fun notificationResourcesFollowTheInAppSelectionNotTheDeviceLanguage() {
        val app = RuntimeEnvironment.getApplication()
        val device = app.createConfigurationContext(Configuration(app.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("ro-RO"))
        })
        val cases = listOf(
            AppLanguage.ITALIAN to "TESS MAST: candidati sincronizzati (3)",
            AppLanguage.GERMAN to "TESS MAST: synchronisierte Kandidaten (3)",
            AppLanguage.ENGLISH to "TESS MAST: synchronized candidates (3)",
            AppLanguage.ROMANIAN to "TESS MAST: candidați sincronizați (3)",
        )
        val old = AppLanguageManager.selectedLanguage.value
        try {
            for ((language, expected) in cases) {
                AppLanguageManager.setLanguage(app, language)
                val localized = localizedAppContext(device)
                assertEquals(language.code, localized.resources.configuration.locales[0].language)
                assertEquals("ro", device.resources.configuration.locales[0].language)
                assertEquals(expected, localized.getString(R.string.notif_mast_title, 3))
                assertTrue(localized.getString(R.string.notif_toi_title, "987654321").endsWith("TIC 987654321"))
            }
            AppLanguageManager.setLanguage(app, AppLanguage.ITALIAN)
            val italian = localizedAppContext(device)
            val signal = italian.getString(R.string.notif_toi_summary, 421, 3.25)
            assertTrue(signal.contains("421 ppm"))
            assertTrue(signal.contains("3,3σ"))
            assertTrue(signal.contains("Non è una nuova rilevazione fotometrica."))
            val below = italian.getString(R.string.notif_transit_below, -1.5, 23.1)
            assertTrue(below.contains("-1,5°"))
            assertTrue(below.contains("23,1°"))
        } finally {
            AppLanguageManager.setLanguage(app, old)
        }
    }

}
