package com.synthesis.service.worker

import com.synthesis.engine.xilon.HunterEphemeris
import org.json.JSONObject

internal object HunterExoMast {
    private val tce = Regex("(s[0-9]{4}-s[0-9]{4}):TCE_([1-9][0-9]{0,2})")
    data class Ref(val span: String, val number: Int) {
        val label get() = "$span:TCE_$number"
    }

    fun listUrl(tic: Long) = "https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/$tic/tces/"
    fun infoUrl(tic: Long, ref: Ref) =
        "https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/$tic/info/?tce=${ref.number}&sector=${ref.span}"

    fun list(body: String): List<Ref> {
        val rows = JSONObject(body).getJSONArray("TCE")
        require(rows.length() <= 250)
        return (0 until rows.length()).map {
            val m = requireNotNull(tce.matchEntire(rows.getString(it)))
            val span = m.groupValues[1]
            require(span.substring(1, 5).toInt() in 1..span.substring(7, 11).toInt())
            Ref(span, m.groupValues[2].toInt())
        }.distinct()
    }

    fun ephemeris(body: String, requestedTic: Long, ref: Ref): HunterEphemeris {
        // DV Primary Header may describe a different sector. Use the event-specific extension.
        val header = JSONObject(body).getJSONObject("DV Data Header")
        require(header.getLong("TICID") == requestedTic && header.getString("EXTNAME") == "TCE_${ref.number}" &&
            header.getString("SECTORS") == ref.span && header.getString("SIMDATA") == "0" && header.getString("TIMESYS") == "TDB" &&
            header.getString("TIMEUNIT") == "d" && header.getString("TIMEREF") == "SOLARSYSTEM" && header.getDouble("BJDREFI") == 2457000.0 &&
            header.getDouble("BJDREFF") == 0.0)
        return HunterEphemeris(requestedTic, header.getDouble("TPERIOD"), header.getDouble("TEPOCH"), header.getDouble("TDUR"))
    }

    fun disposition(matchedTces: Int, toiHostEntries: Int, confirmedHostEntries: Int): HunterStatus.Kind =
        when {
            matchedTces > 0 -> HunterStatus.Kind.TCE_REDETECTED
            confirmedHostEntries > 0 -> HunterStatus.Kind.CATALOGUED_HOST
            toiHostEntries > 0 -> HunterStatus.Kind.KNOWN_UNCONFIRMED
            else -> HunterStatus.Kind.NO_CATALOG_MATCH
        }

    fun needsManualReview(kind: HunterStatus.Kind): Boolean = kind in setOf(
        HunterStatus.Kind.KNOWN_UNCONFIRMED, HunterStatus.Kind.CATALOGUED_HOST, HunterStatus.Kind.NO_CATALOG_MATCH,
    )

    fun <T> parseChecked(block: () -> T): T = try {
        block()
    } catch (e: org.json.JSONException) {
        throw IllegalArgumentException("Invalid Exo.MAST response", e)
    }
}
