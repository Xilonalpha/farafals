package com.synthesis.data.repository

import com.google.gson.JsonObject

/** Preserve the complete Exo.MAST response, including distinct search spans for the same TCE number. */
internal fun parseExoMastTceLabels(payload: JsonObject): List<String> {
    val list = payload.get("TCE") ?: error("Exo.MAST response lacks the TCE array")
    require(list.isJsonArray) { "Invalid Exo.MAST TCE array" }
    return list.asJsonArray.map { row ->
        require(row.isJsonPrimitive && row.asJsonPrimitive.isString) { "Invalid Exo.MAST TCE label" }
        row.asString.also { require(it.isNotBlank()) { "Empty Exo.MAST TCE label" } }
    }
}
