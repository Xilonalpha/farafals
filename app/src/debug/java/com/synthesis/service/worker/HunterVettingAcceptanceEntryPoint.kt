package com.synthesis.service.worker

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Debug APK only: instrumentation exercises the real application's injected
 * vetting service without a replacement provider or a fabricated worker receipt. */
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface HunterVettingAcceptanceEntryPoint {
    fun hunterAutonomousVetting(): HunterAutonomousVetting
}
