package com.synthesis.data.remote.dto

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.annotations.SerializedName

// Sentinel Hub Catalog API Response
// Endpoint: POST https://services.sentinel-hub.com/api/v1/catalog/search
// Body: {"bbox": [...], "datetime": "...", "collections": ["sentinel-2-l2a"], "limit": 50}

data class SentinelCatalogRequest(
    @SerializedName("bbox") val bbox: List<Double>?,
    @SerializedName("datetime") val datetime: String?,
    @SerializedName("collections") val collections: List<String>?,
    @SerializedName("limit") val limit: Int = 50
)

data class SentinelCatalogResponse(
    @SerializedName("type") val type: String?,
    @SerializedName("features") val features: List<SentinelFeature>?,
    @SerializedName("context") val context: SentinelContext?
)

data class SentinelFeature(
    @SerializedName("id") val id: String?,
    @SerializedName("bbox") val bbox: List<Double>?,
    @SerializedName("geometry") val geometry: SentinelGeometry?,
    @SerializedName("properties") val properties: SentinelProperties?
)

/**
 * SYN-544: Supports both GeoJSON Polygon (3-level numeric array) and MultiPolygon (4-level numeric array)
 * without failing Gson deserialization.
 */
data class SentinelGeometry(
    @SerializedName("type") val type: String?,
    @SerializedName("coordinates") val coordinates: JsonElement?
) {
    /**
     * Parses both Polygon and MultiPolygon into a uniform list of polygons:
     * Polygon -> list of 1 polygon (list of rings -> list of [lon, lat]).
     * MultiPolygon -> list of N polygons.
     * Returns emptyList() if the geometry type or coordinate nesting is invalid.
     */
    fun parsePolygons(): List<List<List<List<Double>>>> {
        val arr = coordinates?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
        return when (type) {
            "Polygon" -> {
                val poly = parsePolygon(arr) ?: return emptyList()
                listOf(poly)
            }
            "MultiPolygon" -> {
                val polys = mutableListOf<List<List<List<Double>>>>()
                for (el in arr) {
                    if (!el.isJsonArray) return emptyList()
                    val poly = parsePolygon(el.asJsonArray) ?: return emptyList()
                    polys.add(poly)
                }
                polys
            }
            else -> emptyList()
        }
    }

    fun isValidGeoJsonGeometry(): Boolean = parsePolygons().isNotEmpty()

    private fun parsePolygon(polyArr: JsonArray): List<List<List<Double>>>? {
        if (polyArr.size() == 0) return null
        val rings = mutableListOf<List<List<Double>>>()
        for (ringEl in polyArr) {
            if (!ringEl.isJsonArray) return null
            val ringArr = ringEl.asJsonArray
            if (ringArr.size() < 4) return null
            val ring = mutableListOf<List<Double>>()
            for (ptEl in ringArr) {
                if (!ptEl.isJsonArray) return null
                val ptArr = ptEl.asJsonArray
                if (ptArr.size() < 2) return null
                if (!ptArr[0].isJsonPrimitive || !ptArr[0].asJsonPrimitive.isNumber ||
                    !ptArr[1].isJsonPrimitive || !ptArr[1].asJsonPrimitive.isNumber) return null
                val lon = runCatching { ptArr[0].asDouble }.getOrNull() ?: return null
                val lat = runCatching { ptArr[1].asDouble }.getOrNull() ?: return null
                if (!lon.isFinite() || !lat.isFinite() || lon !in -180.0..180.0 || lat !in -90.0..90.0) return null
                ring.add(listOf(lon, lat))
            }
            if (ring.first() != ring.last() || ring.dropLast(1).distinct().size < 3) return null
            rings.add(ring)
        }
        return rings
    }
}

data class SentinelProperties(
    @SerializedName("datetime") val datetime: String?,
    @SerializedName("eo:cloud_cover") val cloudCover: Double?,
    @SerializedName("sara:resolution") val resolution: Double?,
    @SerializedName("sar:polarizations") val polarizations: List<String>?,
    @SerializedName("sar:instrument_mode") val instrumentMode: String?,
    @SerializedName("collection") val collection: String?,
    @SerializedName("proj:epsg") val epsg: Int?
)

data class SentinelContext(
    @SerializedName("limit") val limit: Int?,
    @SerializedName("returned") val returned: Int?
)
