package com.synthesis.data.repository.xilon

import org.junit.Assert.*
import org.junit.Test

class PureTicToiPagingTest {
    @Test fun followsProviderLexicalOrderAndKeepsTrailingZeroes() {
        val pages = listOf(listOf("1049.01", "105.01"), listOf("1050.01", "1050.10"), listOf("1056.01"))
        var cursor: String? = null
        for (page in pages) {
            val query = PureTicToiPaging.query("toi,toi as archive_toi_key", cursor, pageSize = 2)
            assertTrue(query.contains("order by toi asc"))
            cursor?.let { assertTrue(query.contains("toi > '$it'")) }
            cursor = PureTicToiPaging.verifiedEnd(page, cursor, 2)
        }
        assertEquals("1056.01", cursor)
        assertEquals("1050.10", PureTicToiPaging.verifiedEnd(pages[1], "105.01", 2))
    }

    @Test fun refusesDuplicatesMissingKeysReorderedAndOversizedPages() {
        for (page in listOf(listOf("105.01"), listOf("1050.01", "1050.01"),
            listOf("1056.01", "1050.01"), listOf(null), listOf("1050.1"),
            listOf("1050.01", "1056.01", "1057.01"))) {
            assertThrows(IllegalArgumentException::class.java) {
                PureTicToiPaging.verifiedEnd(page, "105.01", 2)
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            PureTicToiPaging.query("toi", "105.01' OR '1'='1")
        }
    }

    @Test fun crosses150And200WithoutUsingUiEligibilityAsCursor() {
        val ids = (1000..1351).map { "$it.01" }
        var cursor: String? = null
        val accepted = mutableListOf<String>()
        val requestedSizes = mutableListOf<Int>()
        for (page in ids.chunked(PureTicToiPaging.PAGE_SIZE)) {
            requestedSizes += page.size
            cursor = PureTicToiPaging.verifiedEnd(page, cursor)
            // Mimic downstream coordinate vetting: reject the last row of each page.
            accepted += page.dropLast(1)
        }
        assertEquals(listOf(150, 150, 52), requestedSizes)
        assertEquals("1351.01", cursor)
        assertFalse("1149.01" in accepted)
        assertTrue("1150.01" in accepted)
        assertTrue("1200.01" in accepted)
        assertEquals("1351.01", PureTicToiPaging.verifiedEnd(emptyList(), cursor))
    }
}
