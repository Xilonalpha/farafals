package com.synthesis.engine.xilon

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class MastPagedRows(val rows: JsonArray, val complete: Boolean)

/** A partial/error/conflicting response is never treated as an exhaustive roster. */
internal suspend fun readMastPagedRows(
    request: JsonObject,
    invoke: suspend (String) -> JsonObject
): MastPagedRows {
    val result = JsonArray()
    val seen = hashSetOf<String>()
    var page = 1
    var expected: Pair<Int, Int>? = null
    while (true) {
        currentCoroutineContext().ensureActive()
        val response = try {
            invoke(request.deepCopy().apply { addProperty("page", page) }.toString())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return MastPagedRows(result, false)
        }
        val data = response.get("data")?.takeIf { it.isJsonArray }?.asJsonArray
            ?: return MastPagedRows(result, false)
        var duplicate = false
        for (row in data) {
            if (!row.isJsonObject) {
                duplicate = true
                continue
            }
            val key = listOf("dataURI", "obsid").firstNotNullOfOrNull { field ->
                row.asJsonObject.get(field)?.takeIf { it.isJsonPrimitive }?.asString
                    ?.takeIf { it.isNotBlank() }?.let { "$field:$it" }
            } ?: row.toString()
            if (!seen.add(key)) duplicate = true else result.add(row)
        }
        if (duplicate || response.get("status")?.takeIf { it.isJsonPrimitive }?.asString != "COMPLETE")
            return MastPagedRows(result, false)
        val paging = response.get("paging")?.takeIf { it.isJsonObject }?.asJsonObject
            ?: return MastPagedRows(result, false)
        fun field(key: String) =
            paging.get(key)?.takeIf { it.isJsonPrimitive }?.asString?.toIntOrNull()
        val pages = field("pagesFiltered") ?: return MastPagedRows(result, false)
        val rows = field("rowsFiltered") ?: return MastPagedRows(result, false)
        val perPage = field("pageSize") ?: return MastPagedRows(result, false)
        if (field("page") != page || field("rows") != data.size() || perPage <= 0 ||
            pages < 0 || rows < 0 || result.size() > rows || data.size() > perPage)
            return MastPagedRows(result, false)
        if (expected == null) expected = pages to rows
        else if (expected != (pages to rows)) return MastPagedRows(result, false)
        if (page >= pages) return MastPagedRows(result, result.size() == rows)
        if (data.size() != perPage) return MastPagedRows(result, false)
        page++
    }
}
