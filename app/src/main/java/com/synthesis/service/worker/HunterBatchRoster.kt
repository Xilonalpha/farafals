package com.synthesis.service.worker

import android.content.Context
import com.synthesis.engine.xilon.PlanetHunterPolicy
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Read-only bridge from Hunter's checksum-verified SPOC seed indexes to MAST Batch. */
@Singleton
class HunterBatchRoster @Inject constructor(@ApplicationContext private val context: Context) {
    internal data class Page(val rosterKey: String, val discoverySector: Int, val nextAfter: Long,
                             val ids: List<Long>, val hasMore: Boolean)
    internal fun page(priorKey: String?, afterTic: Long, length: Int): Page {
        require(afterTic >= 0 && length in 1..100)
        val pair = AutonomousPlanetHunterSettings.selected(AutonomousPlanetHunterSettings.prefs(context))
        val cache = HunterMastIndexCache(File(context.noBackupFilesDir, "hunter-index-v1"))
        val loaded = (pair.discovery + pair.validation).map { sector ->
            val bytes = cache.read(sector, 10 * 1024 * 1024)
                ?: throw IllegalStateException("Hunter SPOC index unavailable: S$sector")
            val digest = HunterResumableTransport.sha(bytes)
            PlanetHunterPolicy.index(bytes.toString(Charsets.UTF_8), sector).keys to digest
        }
        val digest = (listOf(pair.name) + loaded.map { it.second }).joinToString(":")
        val cursor = if (priorKey == digest) afterTic else 0
        val ids = select(loaded.map { it.first }, cursor, length + 1)
        return Page(digest, pair.a, ids.take(length).lastOrNull() ?: cursor, ids.take(length), ids.size > length)
    }

    internal companion object {
        fun select(indexes: List<Set<Long>>, afterTic: Long, count: Int): List<Long> {
            require(indexes.isNotEmpty() && count > 0 && afterTic >= 0)
            return indexes.minBy { it.size }.asSequence()
                .filter { tic -> tic > afterTic && indexes.all { tic in it } }.sorted().take(count).toList()
        }
    }
}
