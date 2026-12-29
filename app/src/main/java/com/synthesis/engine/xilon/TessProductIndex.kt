package com.synthesis.engine.xilon

import java.io.IOException
import java.util.zip.GZIPInputStream

/** Product names only. Photometry must still be downloaded and verified. */
internal object TessProductIndex {
    data class Product(val sector: Int, val uri: String)
    private val canonical = Regex("""tess[0-9]{13}-s([0-9]{4})-([0-9]{16})-[0-9]{4}-s_lc\.fits""")
    private val idPattern = Regex("[1-9][0-9]{0,15}")

    fun lookup(tic: String, exclude: Int? = null): List<Product> {
        if (!idPattern.matches(tic)) return emptyList()
        val padded = tic.padStart(16, '0')
        return try {
            val stream = javaClass.getResourceAsStream("/tess120/${padded.takeLast(2)}.gz")
                ?: return emptyList()
            stream.use { raw ->
                GZIPInputStream(raw).bufferedReader(Charsets.US_ASCII).useLines { lines ->
                    lines.filter { it.contains("-$padded-") }.mapNotNull { name ->
                        val match = canonical.matchEntire(name) ?: return@mapNotNull null
                        val sector = match.groupValues[1].toInt()
                        if (match.groupValues[2] != padded || sector <= 0 || sector == exclude) null
                        else Product(sector, "mast:TESS/product/$name")
                    }.sortedWith(compareBy<Product> {
                        if (exclude == null) -it.sector else kotlin.math.abs(it.sector - exclude)
                    }.thenByDescending { it.sector }.thenByDescending { it.uri })
                        .distinctBy { it.sector }.toList()
                }
            }
        } catch (_: IOException) {
            emptyList()
        }
    }
}
