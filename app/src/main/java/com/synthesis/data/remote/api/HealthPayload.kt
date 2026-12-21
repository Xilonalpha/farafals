package com.synthesis.data.remote.api

import com.google.gson.JsonObject
import com.google.gson.JsonParser

private fun JsonObject.cleanProbe() = listOf("error", "errors", "exception").none { has(it) }

internal fun JsonObject.probeArray(key: String) =
    cleanProbe() && get(key)?.isJsonArray == true

internal fun JsonObject.probeObject(key: String) =
    cleanProbe() && get(key)?.isJsonObject == true

internal fun JsonObject.horizonsProbe(): Boolean {
    if (!cleanProbe()) return false
    val signature = get("signature")?.takeIf { it.isJsonObject }?.asJsonObject ?: return false
    if (signature.get("source")?.takeIf { it.isJsonPrimitive }?.asString != "NASA/JPL Horizons API" ||
        signature.get("version")?.takeIf { it.isJsonPrimitive }?.asString?.matches(Regex("1[.][0-9]+")) != true) return false
    val result = get("result")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString ?: return false
    var exactTarget = false
    var exactCenter = false
    var geocentric = false
    var rows = 0
    return try {
        com.synthesis.data.repository.walkInvestigationHorizonsTable(result.lineSequence(), "OBSERVER", preamble = { line ->
            val field = line.trim()
            val identity = field.substringAfter(':').substringBefore('{').trim()
            when {
                field.startsWith("Target body name:") -> {
                    check(!exactTarget && identity == "Mars (499)")
                    exactTarget = true
                }
                field.startsWith("Center body name:") -> {
                    check(!exactCenter && identity == "Earth (399)")
                    exactCenter = true
                }
                field.startsWith("Center-site name:") -> {
                    check(!geocentric && identity == "GEOCENTRIC")
                    geocentric = true
                }
            }
        }) { line ->
            check(line.startsWith("2024-Jan-${(1 + rows).toString().padStart(2, '0')} 00:00,"))
            rows++
        }
        exactTarget && exactCenter && geocentric && rows == 2
    } catch (_: IllegalStateException) {
        false
    }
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
