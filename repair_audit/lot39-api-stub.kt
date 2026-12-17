package com.synthesis.data.remote.api
class ExoplanetArchiveApi { suspend fun queryConfirmedTable(query: String): List<Row> = emptyList() }
data class Row(val discFacility: String? = null)
