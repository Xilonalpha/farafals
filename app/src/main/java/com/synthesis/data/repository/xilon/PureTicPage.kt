package com.synthesis.data.repository.xilon

import android.database.sqlite.SQLiteDatabase
import com.google.gson.Gson
import com.synthesis.domain.model.xilon.PureTicCandidate
import com.synthesis.domain.model.xilon.TicSortOption
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class TicFilter(
    val query: String = "",
    val habitable: Boolean = false,
    val type: String = "ALL",
    val sort: TicSortOption = TicSortOption.LIVE_NEWEST
) {
    private companion object { val radiusKeys = setOf("SUPER_EARTH","NEPTUNE","JOVIAN") }
    private val needle = query.trim().lowercase()

    fun accepts(c: PureTicCandidate): Boolean {
        if (habitable && !c.isInHabitableZone) return false
        if (needle.isNotEmpty() && !c.ticId.contains(needle) &&
            !c.name.lowercase().contains(needle) && !c.sector.lowercase().contains(needle)) return false
        // Numeric display bins used by the archive. They are not composition classes.
        val radius = if (type in radiusKeys) c.toiCatalogRadiusEarth?.takeIf { it.isFinite() && it > 0.0 }
            ?: com.synthesis.engine.physics.AstrophysicsConstants.earthRadiusFromTransitDepth(
                c.stellarRadiusSun,c.transitDepthPpm
            ).takeIf { it.isFinite() && it > 0.0 && c.transitDepthPpm < 1_000_000.0 }
        else null
        return when (type) {
            "LIVE" -> c.isLiveIngested
            "SUPER_EARTH" -> radius != null && radius < 2.0
            "NEPTUNE" -> radius != null && radius >= 2.0 && radius < 4.0
            "JOVIAN" -> radius != null && radius >= 4.0
            "UNKNOWN_PERIOD" -> c.estimatedPeriodDays?.let { it.isFinite() && it > 0 } != true
            else -> true
        }
    }

    // All keys ascending. Missing measurements follow real ones, even for descending sorts.
    fun rank(c: PureTicCandidate): Double? = when (sort) {
        TicSortOption.LIVE_NEWEST -> 0.0 // retain the original 64-bit timestamp order via ordinal
        TicSortOption.SNR_DESC, TicSortOption.SNR_HIGHEST ->
            c.snrSigma.takeIf { c.snrMeasured && it.isFinite() && it > 0 }?.unaryMinus()
        TicSortOption.DEPTH_DESC -> c.transitDepthPpm.takeIf { it.isFinite() && it > 0 }?.unaryMinus()
        TicSortOption.PERIOD_ASC, TicSortOption.PERIOD_SHORTEST ->
            c.estimatedPeriodDays?.takeIf { it.isFinite() && it > 0 }
        TicSortOption.DISTANCE_ASC -> c.distancePc.takeIf { it.isFinite() && it > 0 }
        TicSortOption.TMAG_BRIGHTEST -> c.apparentMag.takeIf { c.tmagAvailable && it.isFinite() }
    }
}

internal data class TicPage(
    val rows: List<PureTicCandidate> = emptyList(),
    val total: Long = 0,
    val offset: Long = 0,
    val loading: Boolean = false,
    val failed: Boolean = false,
    val filter: TicFilter? = null
) {
    val end get() = offset + rows.size

    fun isNavigableFor(current: TicFilter) = filter == current && !loading && !failed
    companion object { const val SIZE = 15L }
}

/** Scoped to the immutable roster. Keep only the selected keys and order on disk. */
internal class TicPageReader(private val db: SQLiteDatabase, private val gson: Gson) {
    private var total = 0L

    suspend fun index(roster: PureTicRosterReplay, filter: TicFilter) {
        val context = currentCoroutineContext()
        var stagedTotal = 0L
        db.beginTransaction()
        try {
            db.execSQL("DROP TABLE IF EXISTS matches")
            db.execSQL("CREATE TABLE matches(seq INTEGER PRIMARY KEY, missing INTEGER, score REAL, id TEXT)")
            db.execSQL("CREATE INDEX matched_order ON matches(missing,score,seq)")
            db.compileStatement("INSERT INTO matches VALUES(?,?,?,?)").use { insert ->
                roster.read { rows ->
                    for (row in rows) {
                        context.ensureActive()
                        if (!filter.accepts(row)) continue
                        val score = filter.rank(row)
                        insert.bindLong(1, ++stagedTotal)
                        insert.bindLong(2, if (score == null) 1L else 0L)
                        insert.bindDouble(3, score ?: 0.0)
                        insert.bindString(4, row.candidateKey)
                        insert.executeInsert()
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        total = stagedTotal
    }

    fun page(request: Long): TicPage {
        val offset = request.coerceIn(0L, (total - 1).coerceAtLeast(0L)) / TicPage.SIZE * TicPage.SIZE
        val rows = db.rawQuery("""SELECT r.payload FROM matches m CROSS JOIN roster r ON r.key=m.id
            ORDER BY m.missing,m.score,m.seq LIMIT ? OFFSET ?""",
            arrayOf(TicPage.SIZE.toString(), offset.toString())).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(checkNotNull(gson.fromJson(cursor.getString(0), PureTicCandidate::class.java)))
            }
        }
        check(rows.size.toLong() == minOf(TicPage.SIZE, total - offset))
        return TicPage(rows, total, offset)
    }
}
