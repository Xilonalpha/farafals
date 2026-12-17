package com.synthesis.data.remote.dto

import com.google.gson.annotations.SerializedName

// GBIF Occurrence Search Response
// Endpoint: GET https://api.gbif.org/v1/occurrence/search?q={query}&limit={limit}

data class GbifOccurrenceResponse(
    @SerializedName("offset") val offset: Int?,
    @SerializedName("limit") val limit: Int?,
    @SerializedName("endOfRecords") val endOfRecords: Boolean?,
    @SerializedName("count") val count: Int?,
    @SerializedName("results") val results: List<GbifOccurrence>?,
    @SerializedName("facets") val facets: List<GbifFacet>?
)

data class GbifOccurrence(
    @SerializedName("key") val key: Long?,
    @SerializedName("datasetKey") val datasetKey: String?,
    @SerializedName("publishingOrgKey") val publishingOrgKey: String?,
    @SerializedName("installationKey") val installationKey: String?,
    @SerializedName("hostingOrganizationKey") val hostingOrganizationKey: String?,
    @SerializedName("publishingCountry") val publishingCountry: String?,
    @SerializedName("protocol") val protocol: String?,
    @SerializedName("lastCrawled") val lastCrawled: String?,
    @SerializedName("lastParsed") val lastParsed: String?,
    @SerializedName("crawlId") val crawlId: Int?,
    @SerializedName("basisOfRecord") val basisOfRecord: String?,
    @SerializedName("occurrenceStatus") val occurrenceStatus: String?,
    @SerializedName("taxonKey") val taxonKey: Int?,
    @SerializedName("kingdomKey") val kingdomKey: Int?,
    @SerializedName("phylumKey") val phylumKey: Int?,
    @SerializedName("classKey") val classKey: Int?,
    @SerializedName("orderKey") val orderKey: Int?,
    @SerializedName("familyKey") val familyKey: Int?,
    @SerializedName("genusKey") val genusKey: Int?,
    @SerializedName("speciesKey") val speciesKey: Int?,
    @SerializedName("scientificName") val scientificName: String?,
    @SerializedName("kingdom") val kingdom: String?,
    @SerializedName("phylum") val phylum: String?,
    @SerializedName("order") val order: String?,
    @SerializedName("family") val family: String?,
    @SerializedName("genus") val genus: String?,
    @SerializedName("species") val species: String?,
    @SerializedName("genericName") val genericName: String?,
    @SerializedName("specificEpithet") val specificEpithet: String?,
    @SerializedName("taxonRank") val taxonRank: String?,
    @SerializedName("decimalLatitude") val decimalLatitude: Double? = null,
    @SerializedName("decimalLongitude") val decimalLongitude: Double? = null,
    @SerializedName("coordinateUncertaintyInMeters") val coordinateUncertaintyInMeters: Double? = null,
    @SerializedName("elevation") val elevation: Double? = null,
    @SerializedName("depth") val depth: Double? = null,
    @SerializedName("eventDate") val eventDate: String? = null,
    @SerializedName("year") val year: Int? = null,
    @SerializedName("month") val month: Int? = null,
    @SerializedName("day") val day: Int? = null,
    @SerializedName("country") val country: String? = null,
    @SerializedName("countryCode") val countryCode: String? = null,
    @SerializedName("continent") val continent: String? = null,
    @SerializedName("stateProvince") val stateProvince: String? = null,
    @SerializedName("locality") val locality: String? = null,
    @SerializedName("issues") val issues: List<String>? = null,
    @SerializedName("issue") val issue: String? = null,
    @SerializedName("media") val media: List<GbifMedia>? = null,
    @SerializedName("facts") val facts: List<GbifFact>? = null,
    @SerializedName("relations") val relations: List<GbifRelation>? = null
) {
    /**
     * SYN-545: Unified list of GBIF occurrence data-quality issue flags from the standard
     * GBIF v1 `"issues": [...]` array (plus any legacy scalar `"issue"` field if present).
     */
    fun allIssues(): List<String> = buildList {
        issues?.filter { it.isNotBlank() }?.let { addAll(it) }
        issue?.takeIf { it.isNotBlank() && it !in this }?.let { add(it) }
    }
}

data class GbifMedia(
    @SerializedName("type") val type: String?,
    @SerializedName("format") val format: String?,
    @SerializedName("identifier") val identifier: String?
)

data class GbifFact(
    @SerializedName("key") val key: String?,
    @SerializedName("value") val value: String?
)

data class GbifRelation(
    @SerializedName("type") val type: String?,
    @SerializedName("id") val id: String?
)

data class GbifFacet(
    @SerializedName("field") val field: String?,
    @SerializedName("counts") val counts: List<GbifFacetCount>?
)

data class GbifFacetCount(
    @SerializedName("name") val name: String?,
    @SerializedName("count") val count: Int?
)
