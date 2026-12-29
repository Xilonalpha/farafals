package com.synthesis.data.repository.xilon

import android.database.sqlite.SQLiteDatabase
import androidx.room.withTransaction
import com.google.gson.GsonBuilder
import com.synthesis.data.local.SynthesisDatabase
import com.synthesis.domain.model.xilon.PureTicCandidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.file.Files

internal interface PureTicRosterReplay {
    fun reader(): TicPageReader = error("Reader requires a pinned disk roster")
    fun <T> read(consume: (Iterable<PureTicCandidate>) -> T): T
}

/**
 * Disk-backed exact roster; nothing is published before one pinned Room transaction
 * has read every physical live row. Consumers must finish before this method returns.
 */
internal suspend fun <T> readPinnedPureTicRoster(
    database: SynthesisDatabase,
    directory: File,
    bundled: List<PureTicCandidate>,
    pageSize: Int = 128,
    normalize: (PureTicCandidate) -> PureTicCandidate,
    consume: (Iterable<PureTicCandidate>) -> T,
): T = readReplayablePureTicRoster(database, directory, bundled, pageSize, normalize) { it.read(consume) }

internal suspend fun <T> readReplayablePureTicRoster(
    database: SynthesisDatabase,
    directory: File,
    bundled: List<PureTicCandidate>,
    pageSize: Int = 128,
    normalize: (PureTicCandidate) -> PureTicCandidate,
    consume: suspend (PureTicRosterReplay) -> T,
): T = withContext(Dispatchers.IO) {
    require(pageSize in 1..512)
    val context = currentCoroutineContext()
    val spool = Files.createTempDirectory(directory.toPath(), "pure-tic-roster-").toFile()
    try {
        SQLiteDatabase.openOrCreateDatabase(spool.resolve("roster.sqlite"), null).use { scratch ->
            val gson = GsonBuilder().serializeSpecialFloatingPointValues().create()
            scratch.execSQL("""CREATE TABLE roster(key TEXT PRIMARY KEY NOT NULL, stamp INTEGER NOT NULL,
                tier INTEGER NOT NULL, ord INTEGER NOT NULL, payload TEXT NOT NULL)""".trimIndent())
            scratch.execSQL("CREATE TABLE live_name(tic TEXT NOT NULL, name TEXT NOT NULL, PRIMARY KEY(tic,name))")
            scratch.execSQL("CREATE INDEX roster_order ON roster(stamp DESC,tier,ord)")
            val dao = database.pureTicDao()
            // Android SQLite transactions are thread-bound. Each scratch batch is
            // a non-suspending write transaction; reads are pinned by the Room transaction.
            database.withTransaction {
                var after: Long? = null
                while (true) {
                    context.ensureActive()
                    val batch = after?.let { dao.readNextLivePhysicalPage(it, pageSize) }
                        ?: dao.readFirstLivePhysicalPage(pageSize)
                    if (batch.isEmpty()) break
                    check(batch.size <= pageSize)
                    scratch.beginTransaction()
                    try {
                        for (physical in batch) {
                            context.ensureActive()
                            check(after?.let { physical.physicalRowId > it } != false)
                            val row = normalize(physical.entity.toDomainModel())
                            scratch.execSQL("INSERT OR IGNORE INTO live_name VALUES (?,?)", arrayOf(row.ticId, row.name))
                            // Keep the latest logical key; for exact timestamp ties keep the first
                            // physical row (same explicit order as the legacy full roster).
                            val payload = gson.toJson(row)
                            scratch.execSQL("INSERT OR IGNORE INTO roster(key,stamp,tier,ord,payload) VALUES(?,?,0,?,?)",
                                arrayOf(row.candidateKey, row.ingestionTimestamp, physical.physicalRowId, payload))
                            scratch.execSQL("UPDATE roster SET stamp=?,ord=?,payload=? WHERE key=? AND stamp < ?",
                                arrayOf(row.ingestionTimestamp, physical.physicalRowId, payload,
                                    row.candidateKey, row.ingestionTimestamp))
                            after = physical.physicalRowId
                        }
                        scratch.setTransactionSuccessful()
                    } finally { scratch.endTransaction() }
                }
            }
            bundled.forEachIndexed { order, raw ->
                context.ensureActive()
                val row = normalize(raw)
                // A live name suppresses a seed even when the contributing physical
                // row lost a different logical-key tie in the previous step.
                scratch.execSQL("""INSERT OR IGNORE INTO roster(key,stamp,tier,ord,payload)
                    SELECT ?,?,1,?,? WHERE NOT EXISTS (SELECT 1 FROM live_name WHERE tic=? AND name=?)""".trimIndent(),
                    arrayOf(row.candidateKey, row.ingestionTimestamp, order, gson.toJson(row), row.ticId, row.name))
            }
            return@withContext consume(object : PureTicRosterReplay {
                override fun reader() = TicPageReader(scratch, gson)
                override fun <T> read(consume: (Iterable<PureTicCandidate>) -> T): T {
                    return scratch.rawQuery("SELECT payload FROM roster ORDER BY stamp DESC,tier ASC,ord ASC", null).use { cursor ->
                        var used = false
                        consume(Iterable {
                            check(!used)
                            used = true
                            object : Iterator<PureTicCandidate> {
                                private var more = cursor.moveToNext()
                                override fun hasNext() = more
                                override fun next(): PureTicCandidate {
                                    if (!more) throw NoSuchElementException()
                                    context.ensureActive()
                                    val row = checkNotNull(gson.fromJson(cursor.getString(0), PureTicCandidate::class.java))
                                    more = cursor.moveToNext()
                                    return row
                                }
                            }
                        })
                    }
                }
            })
        }
    } finally { spool.deleteRecursively() }
}
