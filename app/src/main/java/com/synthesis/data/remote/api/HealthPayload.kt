package com.synthesis.data.remote.api

import com.google.gson.JsonObject
import com.google.gson.JsonParser

private fun JsonObject.cleanProbe() = listOf("error", "errors", "exception").none { has(it) }

internal fun JsonObject.probeArray(key: String) =
    cleanProbe() && get(key)?.isJsonArray == true

internal fun JsonObject.probeObject(key: String) =
    cleanProbe() && get(key)?.isJsonObject == true

internal fun JsonObject.horizonsProbe(): Boolean {
    val result = get("result") ?: return false
    return cleanProbe() && result.isJsonPrimitive && result.asJsonPrimitive.isString &&
        result.asString.contains("Mars", ignoreCase = true) && result.asString.contains("499")
}

internal fun donkiProbe(body: String): Boolean {
    val entries = try {
        JsonParser.parseString(body)
    } catch (_: com.google.gson.JsonParseException) {
        return false
    }
    return entries.isJsonArray && entries.asJsonArray.all { element ->
        if (!element.isJsonObject) return@all false
        val row = element.asJsonObject
        val id = row.get("flrID")
        row.cleanProbe() && id != null && id.isJsonPrimitive &&
            id.asJsonPrimitive.isString && id.asString.isNotBlank()
    }
}
