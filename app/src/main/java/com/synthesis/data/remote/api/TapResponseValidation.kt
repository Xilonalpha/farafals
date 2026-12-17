package com.synthesis.data.remote.api

import com.google.gson.JsonObject
import com.google.gson.JsonArray

/** A nonempty JSON envelope is not evidence of a successful catalog query. */
internal fun JsonObject.requireTapRows(): JsonArray {
    require(!has("error") && !has("errors")) { "TAP error response" }
    val rows = get("data")
    require(rows != null && rows.isJsonArray) { "Missing TAP data array" }
    val metadata = get("metadata")
    require(metadata != null && metadata.isJsonArray && metadata.asJsonArray.size() > 0) {
        "Missing TAP column metadata"
    }
    val width = metadata.asJsonArray.size()
    require(rows.asJsonArray.all { it.isJsonArray && it.asJsonArray.size() == width }) {
        "Malformed TAP row"
    }
    return rows.asJsonArray
}

internal fun JsonObject.hasTapProbeRow(): Boolean = requireTapRows().any { row ->
    row.asJsonArray.size() == 1 && row.asJsonArray[0].isJsonPrimitive &&
        row.asJsonArray[0].asString.isNotBlank()
}
