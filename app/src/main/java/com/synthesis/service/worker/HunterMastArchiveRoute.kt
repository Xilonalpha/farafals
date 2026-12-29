package com.synthesis.service.worker

import java.io.EOFException
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException

/**
 * Two official names of the STScI archive. Use a fresh transport origin after
 * an exhausted retryable failure, never for TLS, rate-limit or invalid data
 * failures. Each URL gets its own byte-range checkpoint and trust checks.
 */
internal object HunterMastArchiveRoute {
    private const val PRIMARY = "https://archive.stsci.edu"
    private const val ALIAS = "https://stdatu.stsci.edu"

    fun indexUrls(sector: Int): List<String> {
        require(sector > 0)
        val path = "/missions/tess/download_scripts/sector/tesscurl_sector_${sector}_lc.sh"
        return listOf(PRIMARY + path, ALIAS + path)
    }

    data class Delivered<T>(val value: T, val sourceUrl: String)

    private fun fallbackEligible(error: IOException): Boolean {
        val chain = generateSequence<Throwable>(error) { it.cause }.take(16).toList()
        if (chain.any { it is SSLException || it is CertificateException ||
                it is java.security.cert.CertPathValidatorException ||
                it is HunterResumableTransport.LocalStorage || it is HunterResumableTransport.TooLarge }) return false
        if (error is HunterResumableTransport.Http)
            return error.status in setOf(500, 502, 503, 504) && error.retryAfter == null
        return chain.any { it is EOFException || it is SocketTimeoutException ||
            it is SocketException || it is UnknownHostException }
    }

    suspend fun <T> fetchIndex(sector: Int, download: suspend (String) -> T): Delivered<T> {
        val urls = indexUrls(sector)
        try {
            return Delivered(download(urls[0]), urls[0])
        } catch (e: IOException) {
            if (!fallbackEligible(e)) throw e
            // Do not mix partial files or carry an ETag across origins.
            return Delivered(download(urls[1]), urls[1])
        }
    }
}
