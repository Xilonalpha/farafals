package com.synthesis.service.worker

/** WorkManager reuses the work UUID across process death and retry.
 * For periodic UUIDs, keep successful-cycle receipts through the retry window,
 * then allow the next (roughly 12-hour) OS-driven cycle.
 */
internal object PlanetHunterRunResume {
    const val RUN_REPLAY_GUARD_MS=10L*60*60*1000
    data class Checkpoint(
        val pair: String,
        val resolved: Int = 0,
        val doneAt: Long = 0,
    )
    fun resume(checkpoint: Checkpoint?, requestedPair: String, immediate: Boolean, now: Long): Checkpoint? {
        if (checkpoint==null) return Checkpoint(requestedPair)
        if (checkpoint.doneAt==0L) return checkpoint
        if (immediate || now <= checkpoint.doneAt || now-checkpoint.doneAt<RUN_REPLAY_GUARD_MS) return null
        return Checkpoint(requestedPair)
    }
}
