package com.synthesis.data.repository.exoplanet

import android.database.sqlite.SQLiteDatabase
import com.google.gson.GsonBuilder
import com.synthesis.domain.model.ExoplanetCandidate
import com.synthesis.domain.model.TfopwgDisposition
import java.io.File
import java.nio.file.Files
import java.util.Locale

// Only anonymous Pure TIC rows with an actual positive period describe a
// separate timing hypothesis. Preserve exact values, without inferring novelty.
internal fun ExoplanetCandidate.localSignalPeriod(): Double? =
    orbitalPeriodDays?.takeIf { officialToiId == null &&
        catalogSource == com.synthesis.domain.model.ExoplanetCatalogSource.PURE_TIC_CATALOG &&
        it.isFinite() && it > 0.0 }

internal fun mixedCatalogIdentity(row: ExoplanetCandidate) =
    row.archiveObjectKey ?: row.officialToiId?.let { "TOI:$it" } ?:
        "LOCAL:${row.ticId.trim().uppercase(Locale.ROOT)}:${row.toiId.trim().uppercase(Locale.ROOT)}" +
            (row.localSignalPeriod()?.let { ":periodBits=${it.toRawBits()}" } ?: "")

/** Ephemeral, exact join for one mixed snapshot, with bounded result cursor. */
internal class MixedCatalogDiskJoin(root: File) : AutoCloseable {
    private val dir = Files.createTempDirectory(root.toPath(), "mixed-join-").toFile()
    private val db = try {
        SQLiteDatabase.openOrCreateDatabase(File(dir, "join.sqlite"), null)
    } catch (e: Exception) {
        dir.deleteRecursively()
        throw e
    }
    private val gson = GsonBuilder().serializeSpecialFloatingPointValues().create()
    private var sealed = false
    init {
        try {
            db.execSQL("PRAGMA temp_store=FILE")
            db.execSQL("CREATE TABLE source_toi (id TEXT PRIMARY KEY)")
            db.execSQL("CREATE TABLE fallback_toi (id TEXT PRIMARY KEY)")
            db.execSQL("CREATE TABLE named_host (tic TEXT PRIMARY KEY)")
            db.execSQL("CREATE TABLE official_key (identity TEXT PRIMARY KEY)")
            db.execSQL("CREATE TABLE official_link (id TEXT PRIMARY KEY)")
            db.execSQL("CREATE TABLE candidates (seq INTEGER PRIMARY KEY, identity TEXT NOT NULL, kind INTEGER NOT NULL, anonymous_tic TEXT, local INTEGER NOT NULL, sortkey TEXT NOT NULL, payload TEXT NOT NULL)")
            db.execSQL("CREATE TABLE chosen (identity TEXT PRIMARY KEY, seq INTEGER NOT NULL)")
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    private fun present(table: String, key: String) =
        db.rawQuery("SELECT 1 FROM $table WHERE ${if (table == "named_host") "tic" else "id"} = ?",
            arrayOf(key)).use { it.moveToFirst() }

    fun sourceToi(id: String) {
        check(!sealed && id.isNotBlank())
        db.execSQL("INSERT INTO source_toi VALUES (?)", arrayOf(id))
    }

    private fun add(candidate: ExoplanetCandidate, kind: Int) {
        check(!sealed)
        val toi = candidate.officialToiId
        val tic = candidate.ticId.archiveTicDigits()
        if (kind == 0) db.execSQL("INSERT INTO official_key VALUES (?)", arrayOf(mixedCatalogIdentity(candidate)))
        if (kind == 0 && toi != null) db.execSQL("INSERT OR IGNORE INTO official_link VALUES (?)", arrayOf(toi))
        if (kind != 1 && toi != null && tic != null) db.execSQL("INSERT OR IGNORE INTO named_host VALUES (?)", arrayOf(tic))
        val anonymousTic = tic.takeIf { kind == 2 && toi == null && candidate.localSignalPeriod() == null }
        db.execSQL("INSERT INTO candidates (identity,kind,anonymous_tic,local,sortkey,payload) VALUES (?,?,?,?,?,?)",
            arrayOf(mixedCatalogIdentity(candidate), kind, anonymousTic, if (candidate.isLocalSnapshot) 1 else 0,
                candidate.candidateName.lowercase(Locale.ROOT), gson.toJson(candidate)))
    }

    fun official(row: ExoplanetCandidate) = add(row, 0)
    fun offline(row: ExoplanetCandidate) {
        val toi = row.officialToiId
        if (toi != null) {
            if (present("source_toi", toi)) return
            db.execSQL("INSERT OR IGNORE INTO fallback_toi VALUES (?)", arrayOf(toi))
        }
        add(row, 1)
    }
    fun pure(row: ExoplanetCandidate) {
        if (row.disposition in setOf(TfopwgDisposition.FP, TfopwgDisposition.FA)) return
        val toi = row.officialToiId
        if (toi != null && (present("source_toi", toi) || present("fallback_toi", toi))) return
        add(row, 2)
    }

    /** Source order, including filtered named host registration, matches the legacy population join. */
    fun build(populate: MixedCatalogDiskJoin.() -> Unit) {
        check(!sealed)
        db.beginTransaction()
        try {
            populate()
            db.rawQuery("SELECT 1 FROM official_link o WHERE NOT EXISTS (SELECT 1 FROM source_toi s WHERE s.id=o.id) LIMIT 1", null)
                .use { check(!it.moveToFirst()) { "Official solution references an absent TOI" } }
            db.execSQL("""INSERT OR IGNORE INTO chosen
                SELECT identity,seq FROM candidates c WHERE anonymous_tic IS NULL OR NOT EXISTS
                (SELECT 1 FROM named_host h WHERE h.tic=c.anonymous_tic)
                ORDER BY kind ASC, seq ASC""".trimIndent())
            db.execSQL("CREATE INDEX display_order ON candidates(local,sortkey,seq)")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        sealed = true
    }

    /** Close happens after the consumer finishes; no returned iterator outlives its cursor. */
    fun <T> read(consume: (Iterable<ExoplanetCandidate>) -> T): T {
        check(sealed)
        return db.rawQuery("""SELECT c.payload FROM candidates c WHERE EXISTS
            (SELECT 1 FROM chosen x WHERE x.identity=c.identity AND x.seq=c.seq)
            ORDER BY c.local,c.sortkey,c.seq""".trimIndent(), null).use { cursor ->
            var used = false
            consume(Iterable {
                check(!used); used = true
                object : Iterator<ExoplanetCandidate> {
                    private var next = cursor.moveToNext()
                    override fun hasNext() = next
                    override fun next(): ExoplanetCandidate {
                        if (!next) throw NoSuchElementException()
                        val row = gson.fromJson(cursor.getString(0), ExoplanetCandidate::class.java)
                        next = cursor.moveToNext()
                        return row
                    }
                }
            })
        }
    }

    override fun close() {
        try { db.close() } finally { dir.deleteRecursively() }
    }
}
