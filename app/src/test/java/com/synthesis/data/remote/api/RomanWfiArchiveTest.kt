package com.synthesis.data.remote.api

import org.junit.Assert.*
import org.junit.Test

class RomanWfiArchiveTest {
    private val source = checkNotNull(javaClass.getResourceAsStream("/roman/roman-wfi-program-1008.json"))
        .use { it.readBytes() }
    private val retrieved = "2026-12-21T06:25:00Z"

    @Test fun archivedRealMastResponsePreservesVersionedMetadata() {
        val page = RomanWfiArchive.parse(source, 1008, 0, 2, retrieved)
        assertEquals(2, page.rows.size)
        assertTrue(checkNotNull(page.totalResults) > 2)
        assertEquals(retrieved, page.retrievedAtUtc)
        assertTrue(page.responseSha256.matches(Regex("[a-f0-9]{64}")))
        assertEquals(RomanWfiArchive.ENDPOINT, page.sourceUrl)
        assertTrue(page.rows.all { it.instrument == "WFI" && it.access == "PUBLIC" })
        assertTrue(page.rows.any { it.productLevel == "3, 4" })
    }

    @Test fun rejectsMismatchedFilterPaginationOrInstrument() {
        assertTrue(runCatching { RomanWfiArchive.parse(source, 1009, 0, 2, retrieved) }.isFailure)
        assertTrue(runCatching { RomanWfiArchive.parse(source, 1008, 1, 2, retrieved) }.isFailure)
        val changed = source.decodeToString().replace("\"WFI\"", "\"CGI\"").encodeToByteArray()
        assertTrue(runCatching { RomanWfiArchive.parse(changed, 1008, 0, 2, retrieved) }.isFailure)
    }
    @Test fun cachePreservesOriginalUtcAndRejectsChangedBytesOrQuery() {
        val temp = java.nio.file.Files.createTempDirectory("roman-cache-test").toFile()
        try {
            val file = java.io.File(temp, "metadata.bin")
            val cache = RomanWfiMetadataCache(file)
            val live = RomanWfiArchive.parse(source, 1008, 0, 2, retrieved)
            cache.save(live, source)
            assertEquals(live.copy(locality = "CACHE"), cache.read(1008, 0, 2))
            assertNull(cache.read(1008, 0, 10))
            val bytes = file.readBytes()
            bytes[bytes.lastIndex - 10] = (bytes[bytes.lastIndex - 10].toInt() xor 1).toByte()
            file.writeBytes(bytes)
            assertNull(cache.read(1008, 0, 2))
        } finally { temp.deleteRecursively() }
    }

    @Test fun paginationDoesNotSkipShortPagesOrTruncateAtTwentyThousand() {
        val page = RomanWfiArchive.parse(source, 1008, 0, 2, retrieved)
        assertEquals(2, page.nextOffset())
        assertEquals(20_011, page.copy(offset = 20_010, limit = 10, totalResults = 41_659,
            rows = page.rows.take(1)).nextOffset())
        assertEquals(20_011, page.copy(offset = 20_010, limit = 10, totalResults = null,
            rows = page.rows.take(1)).nextOffset())
        assertNull(page.copy(offset = 20_010, totalResults = 20_012).nextOffset())
        assertNull(page.copy(offset = Int.MAX_VALUE, totalResults = null).nextOffset())
        assertNull(page.copy(totalResults = null, rows = emptyList()).nextOffset())
    }
    @Test fun archivedRealMastPageBeyondFormerOffsetLimitParses() {
        val body = checkNotNull(javaClass.getResourceAsStream("/roman/roman-wfi-program-1055-offset20010.json"))
            .use { it.readBytes() }
        val page = RomanWfiArchive.parse(body, 1055, 20_010, 10, "2026-12-21T08:19:00Z")
        assertEquals(10, page.rows.size)
        assertTrue(checkNotNull(page.totalResults) > 20_020)
        assertEquals(20_020, page.nextOffset())
        assertTrue(page.rows.all { it.instrument == "WFI" })
    }
}
