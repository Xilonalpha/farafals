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

    /**
     * Computational work is bounded per durable grid chunk, independently of
     * the worker's actual wall-clock slice. Once a chunk is committed, renew
     * it in the same still-active attempt rather than refetching the target
     * and indexes. Never renew after the clock deadline; no science trials
     * are discarded or charged again on exact checkpoint reopen.
     */
    internal class GridWorkChunks(val limit:Long) {
        init { require(limit>0) }
        var chunkSpent:Long=0
            private set
        var attemptSpent:Long=0
            private set
        var renewals:Long=0
            private set

        /** The caller supplies committed spectrum count; null means that
         * further new grid work must yield to the real wall-clock deadline. */
        fun nextStop(completed:Int, requested:Int, costPerPoint:Long, wallExpired:Boolean):Int? {
            require(requested>=2 && completed in 0..requested && costPerPoint in 1..limit)
            // Even replay of a complete spectrum is deferred if the actual
            // worker deadline is already reached. It remains on disk; a new
            // attempt can replay it without newly charged period work.
            if(wallExpired)return null
            if(completed==requested)return completed
            if(limit-chunkSpent<costPerPoint){
                chunkSpent=0
                renewals=Math.addExact(renewals,1L)
            }
            val allowance=(limit-chunkSpent)/costPerPoint
            check(allowance>0)
            return (completed+minOf(allowance,(requested-completed).toLong())).toInt()
        }

        /** Call ONLY after durable spectrum.commit. No duplicate or
         * non-increasing callbacks can consume (or reset) the budget. */
        fun committed(previous:Int,current:Int,costPerPoint:Long) {
            require(previous>=0 && current>previous && costPerPoint in 1..limit)
            val added=Math.multiplyExact((current-previous).toLong(),costPerPoint)
            require(added<=limit-chunkSpent)
            chunkSpent+=added
            attemptSpent=Math.addExact(attemptSpent,added)
        }
    }

    /** This is a WorkManager slice budget, never a total-session or target-count deadline. */
    fun sliceExpired(nowMillis: Long, startedMillis: Long, sliceMillis: Long?): Boolean =
        sliceMillis != null && nowMillis - startedMillis >= sliceMillis

}
