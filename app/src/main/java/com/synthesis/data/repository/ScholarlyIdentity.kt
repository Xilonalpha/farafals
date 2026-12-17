package com.synthesis.data.repository

import java.net.URI

object ScholarlyIdentity {
    private val prefix = Regex("10\\.[0-9]+(?:\\.[0-9]+)*/.+")
    fun doi(raw: String): String? {
        var value = raw.trim()
        if (value.startsWith("doi:", ignoreCase = true)) value = value.substring(4).trim()
        if (value.startsWith("https://", true) || value.startsWith("http://", true)) {
            val uri = try { URI(value) } catch (_: Exception) { return null }
            if (uri.host?.lowercase(java.util.Locale.ROOT) !in setOf("doi.org", "dx.doi.org") || uri.rawQuery != null || uri.rawFragment != null || uri.userInfo != null || uri.port != -1) return null
            value = uri.path?.removePrefix("/") ?: return null
        }
        if (!prefix.matches(value) || value.any { it.isWhitespace() || it.isISOControl() }) return null
        return value.map { if (it in 'A'..'Z') it.lowercaseChar() else it }.joinToString("")
    }
    fun url(canonical: String): String = URI("https", "doi.org", "/$canonical", null).toASCIIString()
}
