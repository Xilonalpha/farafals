package com.synthesis

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.synthesis.service.worker.AutonomousPlanetHunterSettings
import com.synthesis.service.worker.TessSurveyWorkManager
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class SynthesisApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var tessSurveyWorkManager: TessSurveyWorkManager

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        AutonomousPlanetHunterSettings.migrate(this)
        // Initialize periodic TESS survey scout only if enabled / first install without resetting user criteria
        tessSurveyWorkManager.initializePeriodicSurveyIfEnabled(this, repeatHours = 6)
    }
}
