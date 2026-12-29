package com.synthesis.data.repository.exoplanet

import android.database.sqlite.SQLiteDatabase
import com.google.gson.Gson
import com.synthesis.domain.model.ExoplanetCandidate
import java.io.File

/** Private scratch database used only after TAP pages have passed count and order checks. */
internal class NasaSqliteMergeIndex(file: File) : NasaArchiveMergeIndex, AutoCloseable {
    private val db = SQLiteDatabase.openOrCreateDatabase(file, null)
    private val gson = Gson()
    init {
        try {
            build {
                db.execSQL("CREATE TABLE src(id INTEGER PRIMARY KEY, bucket TEXT NOT NULL, object_key TEXT NOT NULL UNIQUE, tic TEXT, name_key TEXT, circumbinary INTEGER NOT NULL, json TEXT NOT NULL)")
                db.execSQL("CREATE INDEX src_tic ON src(bucket,tic)")
                db.execSQL("CREATE INDEX src_name ON src(bucket,name_key)")
                db.execSQL("CREATE TABLE toi_offers(host TEXT NOT NULL, toi TEXT NOT NULL, PRIMARY KEY(host,toi))")
                db.execSQL("CREATE TABLE used_aliases(alias TEXT NOT NULL PRIMARY KEY)")
                db.execSQL("CREATE TABLE source_tois(toi TEXT NOT NULL PRIMARY KEY)")
            }
        } catch (failure: Throwable) {
            try { db.close() } catch (close: Throwable) { failure.addSuppressed(close) }
            throw failure
        }
    }
    fun build(block: () -> Unit) {
        db.beginTransaction()
        try {
            block()
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun resetDerived() {
        db.execSQL("DELETE FROM toi_offers")
        db.execSQL("DELETE FROM used_aliases")
    }
    fun insert(table: String, row: ExoplanetCandidate) {
        db.execSQL("INSERT INTO src(bucket,object_key,tic,name_key,circumbinary,json) VALUES(?,?,?,?,?,?)",
            arrayOf<Any?>(table, requireNotNull(row.archiveObjectKey), row.ticId.archiveTicDigits(),
                row.candidateName.archivePlanetNameKey(), if (row.isCircumbinary) 1 else 0, gson.toJson(row)))
    }
    private fun rows(sql: String, args: Array<String>, visit: (ExoplanetCandidate) -> Unit) {
        db.rawQuery(sql,args).use { c ->
            while (c.moveToNext()) visit(checkNotNull(gson.fromJson(c.getString(0), ExoplanetCandidate::class.java)))
        }
    }
    fun addSourceToi(toi: String) {
        db.execSQL("INSERT OR IGNORE INTO source_tois VALUES(?)", arrayOf(toi))
    }
    fun hasSourceToi(toi: String): Boolean = db.rawQuery(
        "SELECT 1 FROM source_tois WHERE toi=?", arrayOf(toi)).use { it.moveToNext() }
    fun forEachSourceToi(visit: (String) -> Unit) {
        db.rawQuery("SELECT toi FROM source_tois ORDER BY toi", null).use { c ->
            while (c.moveToNext()) visit(c.getString(0))
        }
    }
    override fun forEach(table: String, visit: (ExoplanetCandidate) -> Unit) =
        rows("SELECT json FROM src WHERE bucket=? ORDER BY id", arrayOf(table), visit)
    override fun forKey(table: String, column: String, key: String, visit: (ExoplanetCandidate) -> Unit) {
        require(column == "tic" || column == "name_key")
        rows("SELECT json FROM src WHERE bucket=? AND $column=? ORDER BY id", arrayOf(table,key), visit)
    }
    override fun offerToi(confirmed: String, toi: String) {
        db.execSQL("INSERT INTO toi_offers(host,toi) VALUES(?,?)", arrayOf(confirmed,toi))
    }
    override fun uniqueToi(confirmed: String): ExoplanetCandidate? = db.rawQuery(
        "SELECT src.json FROM toi_offers JOIN src ON src.object_key=toi_offers.toi WHERE host=? LIMIT 2", arrayOf(confirmed)
    ).use { c ->
        if (!c.moveToNext()) null else {
            val row = gson.fromJson(c.getString(0), ExoplanetCandidate::class.java)
            if (c.moveToNext()) null else row
        }
    }
    override fun useAlias(alias: String) {
        db.execSQL("INSERT OR IGNORE INTO used_aliases VALUES(?)", arrayOf(alias))
    }
    override fun aliasUsed(alias: String): Boolean = db.rawQuery(
        "SELECT 1 FROM used_aliases WHERE alias=?", arrayOf(alias)).use { it.moveToNext() }
    override fun circumbinaryHost(tic: String): Boolean = db.rawQuery(
        "SELECT 1 FROM src WHERE bucket='pscomppars' AND tic=? AND circumbinary=1 LIMIT 1", arrayOf(tic)).use { it.moveToNext() }
    override fun close() { db.close() }
}
