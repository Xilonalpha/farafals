package com.synthesis.data.repository.xilon

import com.google.gson.JsonObject
import com.synthesis.service.worker.HunterExoMast
import kotlin.math.abs

data class MastEventChoice(
    val tic: String, val sector: String, val tce: String,
    val periodDays: Double, val epochBtjd: Double,
    internal val exactPeriod: String, internal val exactEpoch: String
)

class MastEventSelectionRequired(val choices: List<MastEventChoice>) : IllegalStateException(
    if (choices.isEmpty()) "MAST: niciun antet TCE verificabil; identificarea semnalului rămâne neconcludentă."
    else "Selectează un eveniment TCE verificat. Perioada căutată doar ordonează lista."
)

internal fun verifiedMastEvent(tic: String, sectors: String, tce: String, header: JsonObject): MastEventChoice? {
    if (header.get("TIMEREF")?.takeIf { it.isJsonPrimitive }?.asString != "SOLARSYSTEM") return null
    return runCatching {
        val wrapped = JsonObject().apply { add("DV Data Header", header) }
        val model = HunterExoMast.ephemeris(wrapped.toString(), tic.toLong(),
            HunterExoMast.Ref(sectors, tce.toInt()))
        fun exact(field: String): String {
            val text = header.get(field).asString
            require(text.length <= 80)
            val value = text.toBigDecimal()
            require(value.scale() in -2000..2000)
            return value.stripTrailingZeros().toString()
        }
        MastEventChoice(tic, sectors, tce, model.periodDays, model.epochBtjd,
            exact("TPERIOD"), exact("TEPOCH"))
    }.getOrNull()
}

/** Revalidate the explicit snapshot against fresh metadata, including transit epoch. */
internal fun selectedMastArchiveEvent(available: List<MastEventChoice>, selected: MastEventChoice?): MastEventChoice? {
    if (selected == null) return null
    val current = available.singleOrNull { it.tic == selected.tic && it.sector == selected.sector && it.tce == selected.tce }
    return current?.takeIf { it == selected }
}

/** Browse hints cannot remove a verified alternative or commit a selection. */
internal fun orderMastArchiveChoices(available: List<MastEventChoice>, periodHint: Double?): List<MastEventChoice> {
    val hint = periodHint?.takeIf { it.isFinite() && it > 0.0 } ?: return available
    return available.sortedBy { abs(it.periodDays - hint) / hint }
}
