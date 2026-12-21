package com.synthesis.engine.roman

import java.io.File
import java.io.IOException
import java.net.URI
import java.time.Instant
import javax.net.ssl.HttpsURLConnection

/** One pinned public commissioning product, not a general URL downloader. Call off the UI thread. */
internal object RomanCgiDownload {
    const val product = "cgi_0116302001001001001_20261113t0100303_l2b.fits"
    const val publicUrl = "https://mast.stsci.edu/search/roman_cgi/api/v0.1/retrieve_product?product_name=$product"
    const val readoutUtc = "2026-11-13T01:00:30.3Z"
    const val productBytes = 10_725_120
    const val sha256 = "4c53a81513f93b123277c70a99edb919e8fd8222345770429af9f46f95e9eb78"
    private const val objectHost = "roman-hlpp-arch-stor-l2-ops.s3.us-east-1.amazonaws.com"
    private const val objectPath = "/science_cgi_level_2b/$product"

    internal fun allowedRedirect(raw: String): URI {
        val uri = URI(raw)
        require(uri.scheme == "https" && uri.host == objectHost && uri.port in listOf(-1,443) &&
            uri.rawPath == objectPath && uri.userInfo == null && uri.fragment == null &&
            !uri.rawQuery.isNullOrBlank())
        return uri
    }

    private fun connect(uri: URI): HttpsURLConnection = (uri.toURL().openConnection() as HttpsURLConnection).apply {
        instanceFollowRedirects = false
        connectTimeout = 12_000
        readTimeout = 20_000
        requestMethod = "GET"
        setRequestProperty("Accept", "application/fits, application/octet-stream, binary/octet-stream")
        setRequestProperty("Accept-Encoding", "identity")
    }

    internal fun verifiedImage(bytes: ByteArray): RomanCgiImagePreview = verifiedImage(RomanFitsSource.bytes(bytes))

    internal fun verifiedImage(source: RomanFitsSource): RomanCgiImagePreview {
        require(source.size == productBytes && source.digest() == sha256)
        val image = RomanCgiFitsPreview.parse(source)
        require(image.sha256 == sha256 && image.width == 1024 && image.height == 1024 &&
            image.bitpix == -32 && image.unit == "photoelectron")
        return image.copy(auxiliaryAudit = RomanCgiFitsPreview.auditPinnedL2bAuxiliary(source, image))
    }

    /** Diagnostic replay keeps the live path; the app can reuse verified files offline. */
    @Throws(IOException::class)
    fun fetch(): RomanCgiImagePreview {
        val temp = File.createTempFile("roman-cgi-replay-", ".partial")
        try {
            temp.outputStream().use(::download)
            return verifiedImage(RomanFitsSource.file(temp))
        } finally { temp.delete() }
    }

    fun load(cacheDirectory: File): RomanCgiCacheResult =
        RomanCgiVerifiedCache.loadFile(cacheDirectory, product, productBytes, ::download, ::verifiedImage, Instant::now)

    private fun download(output: java.io.OutputStream) {
        try {
            val first = connect(URI(publicUrl))
            try {
                when (first.responseCode) {
                    200 -> readPinnedSize(first,output)
                    301, 302, 303, 307, 308 -> {
                        val uri = allowedRedirect(requireNotNull(first.getHeaderField("Location")))
                        val second = connect(uri)
                        try {
                            require(second.responseCode == 200)
                            readPinnedSize(second,output)
                        } finally { second.disconnect() }
                    }
                    else -> throw IOException("CGI archive did not return this product")
                }
            } finally { first.disconnect() }
        } catch (_: Exception) {
            // Do not leak signed temporary URL or token through an exception/log/export.
            throw IOException("Pinned Roman CGI commissioning FITS is unavailable or changed")
        }
    }

    private fun readPinnedSize(connection: HttpsURLConnection, output: java.io.OutputStream) {
        val contentLength = connection.contentLengthLong
        require(contentLength < 0 || contentLength == productBytes.toLong())
        connection.inputStream.use { input ->
            val bytes = ByteArray(32*1024)
            var cursor = 0
            while (cursor < productBytes) {
                val n = input.read(bytes,0,minOf(bytes.size,productBytes-cursor))
                require(n > 0) { "Truncated Roman CGI FITS" }
                output.write(bytes,0,n)
                cursor += n
            }
            require(input.read() == -1) { "Oversized Roman CGI FITS" }
        }
    }
}
