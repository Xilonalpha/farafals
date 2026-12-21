package com.synthesis.service.worker

internal enum class HunterRunPhase { IDLE, QUEUED, STARTING, DOWNLOADING, ANALYZING, PAUSED, COMPLETE, STOPPED, FAILED }

internal enum class HunterDownloadProduct {
    INDEX_A, INDEX_B, ECLIPSING_BINARY_CATALOGUE, FITS_A, FITS_B, NASA_TOI, NASA_CONFIRMED, EXOMAST_TCE, EXOFOP_CTOI
}

internal enum class HunterRunSource { MANUAL_FOREGROUND, MANUAL_WORK, PERIODIC_WORK }

internal enum class HunterErrorCode {
    NETWORK, TIMEOUT, HTTP, EMPTY_BODY, UNAUTHORIZED_REDIRECT, TOO_MANY_REDIRECTS,
    PRODUCT_TOO_LARGE, INVALID_DATA, STORAGE_LOW, MEMORY_LOW, FOREGROUND_START_DENIED,
    FOREGROUND_TIMEOUT, WORK_INTERRUPTED, SOURCE_CHANGED, INTERNAL
}

internal data class HunterExecutionSnapshot(
    val phase: HunterRunPhase = HunterRunPhase.IDLE,
    val tic: Long? = null,
    val bytesDownloaded: Long = 0,
    val bytesTotal: Long? = null,
    val httpCode: Int? = null,
    val errorCode: HunterErrorCode? = null,
    val product: HunterDownloadProduct? = null,
    val source: HunterRunSource? = null,
    val stopReason: Int? = null,
    val updatedAtMillis: Long = 0,
    val transportDiagnostic: String? = null,
)

internal object HunterExecutionPolicy {
    fun isCurrent(manualToken: String?, requiredToken: String?, periodicEnabled: Boolean): Boolean =
        if (requiredToken == null) manualToken == null && periodicEnabled else manualToken == requiredToken

    /** This is a WorkManager slice budget, never a total-session or target-count deadline. */
    fun sliceExpired(nowMillis: Long, startedMillis: Long, sliceMillis: Long?): Boolean =
        sliceMillis != null && nowMillis - startedMillis >= sliceMillis

}
