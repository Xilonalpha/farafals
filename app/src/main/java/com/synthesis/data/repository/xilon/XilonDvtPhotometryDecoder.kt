package com.synthesis.data.repository.xilon

import com.google.gson.JsonObject
import com.synthesis.domain.model.xilon.DvtPhotometryProvenance
import com.synthesis.domain.model.xilon.MastPhotometryPoint
import com.synthesis.domain.model.xilon.PhaseUnit
import java.util.Locale

internal data class DecodedXilonDvt(
    val points: List<MastPhotometryPoint>,
    val phaseUnit: PhaseUnit,
    val provenance: DvtPhotometryProvenance
)

/** Decode the exact event's unbinned Exo.MAST DVT projection, not a phase diagram.
 * This endpoint does not expose a chronological TIME vector. */
internal fun decodeXilonDvtPhotometry(
    tic: String, sectors: String, tce: String, header: JsonObject, table: JsonObject,
    periodForFold: Double?, checkActive: () -> Unit = {}
): DecodedXilonDvt? {
    if (header.get("TICID")?.asString != tic || header.get("SECTORS")?.asString != sectors ||
        header.get("EXTNAME")?.asString != "TCE_$tce" || header.get("SIMDATA")?.asString != "0") return null
    fun finite(row: JsonObject, key: String): Double? = row.get(key)
        ?.takeIf { it.isJsonPrimitive }?.asString?.toDoubleOrNull()?.takeIf { it.isFinite() }
    val archivePeriod = finite(header, "TPERIOD")?.takeIf { it > 0.0 }
    require(periodForFold == null || periodForFold == archivePeriod) { "DVT period mismatch" }
    val encoding = xilonDvtPhaseEncoding(table, verifiedDvt = true)
    val unit = when (encoding) {
        "days" -> if (periodForFold != null) PhaseUnit.ORBITAL_PHASE else PhaseUnit.UNKNOWN
        "cycles" -> PhaseUnit.ORBITAL_PHASE
        "hours" -> PhaseUnit.HOURS_FROM_MID_TRANSIT
        else -> PhaseUnit.UNKNOWN
    }
    val fields = table.getAsJsonArray("fields")
    val fluxDefinition = fields?.singleOrNull { field ->
        field.isJsonObject &&
            (field.asJsonObject.get("colname") ?: field.asJsonObject.get("name"))
                ?.asString?.trim()?.equals("LC_DETREND", ignoreCase = true) == true
    }?.asJsonObject
    // The verified TESS DVT schema defines LC_DETREND as dimensionless
    // relative residuals (baseline zero). Never mix LC_INIT into missing samples.
    val fluxUnit = fluxDefinition?.get("unit")?.takeUnless { it.isJsonNull }
        ?.asString?.trim()?.lowercase(Locale.US).orEmpty()
    if (unit == PhaseUnit.UNKNOWN || fluxDefinition == null ||
        fluxUnit !in setOf("", "1", "relative", "dimensionless", "unitless")) return null
    val rows = table.getAsJsonArray("data") ?: error("DVT table has no data")
    val parsed = ArrayList<MastPhotometryPoint>(rows.size())
    for ((idx, elem) in rows.withIndex()) {
        if ((idx and 1023) == 0) checkActive()
        val row = elem.takeIf { it.isJsonObject }?.asJsonObject ?: continue
        val rawPhase = finite(row, "PHASE") ?: continue
        val flux = finite(row, "LC_DETREND") ?: continue
        val phase = if (encoding == "days") rawPhase / requireNotNull(periodForFold) else rawPhase
        if (!phase.isFinite()) continue
        parsed.add(MastPhotometryPoint(phase, flux, finite(row, "MODEL_INIT")))
    }
    val btjd = header.get("TIMESYS")?.asString.equals("TDB", ignoreCase = true) &&
        header.get("TIMEUNIT")?.asString.equals("d", ignoreCase = true) &&
        header.get("TIMEREF")?.asString.equals("SOLARSYSTEM", ignoreCase = true) &&
        finite(header, "BJDREFI") == 2457000.0 && finite(header, "BJDREFF") == 0.0
    val provenance = DvtPhotometryProvenance(tic, sectors, "TCE_$tce",
        "https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/$tic/table/?tce=$tce&sector=$sectors",
        requireNotNull(encoding), "LC_DETREND", finite(header, "TEPOCH").takeIf { btjd },
        "BTJD (BJD_TDB - 2457000 d)".takeIf { btjd },
        tableRowCount = rows.size(), acceptedResidualRowCount = parsed.size)
    return DecodedXilonDvt(parsed, unit, provenance)
}

internal fun xilonDvtPhaseEncoding(table: JsonObject?, verifiedDvt: Boolean): String? {
    val fields = table?.get("fields")?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
    val columns = fields.filter { it.isJsonObject }.map { it.asJsonObject }
    fun label(o: JsonObject, key: String) = o.get(key)?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
    fun name(o: JsonObject) = label(o, "colname").ifBlank { label(o, "name") }.uppercase(Locale.US)
    val column = columns.singleOrNull { name(it) == "PHASE" } ?: return null
    return when (label(column, "unit").lowercase(Locale.US)) {
        "h", "hr", "hrs", "hour", "hours" -> "hours"
        "phase", "cycle", "cycles", "1", "dimensionless", "orbital phase" -> "cycles"
        "d", "day", "days" -> "days"
        "" -> if (verifiedDvt && label(column, "colname") == "PHASE" &&
            columns.map { name(it) }.containsAll(listOf("LC_DETREND", "MODEL_INIT")) &&
            label(column, "description").contains("Phase using period and epoch", ignoreCase = true))
            "days" else null
        else -> null
    }
}
