package com.synthesis.ui.components

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ScientificDocumentWriteTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun streamsMoreThanFormerEightMiBLimitAndCleansStage() = runBlocking {
        val dir = folder.newFolder()
        val out = ByteArrayOutputStream()
        val block = ByteArray(64 * 1024) { (it % 251).toByte() }
        var rolledBack = false
        writeScientificDocument(dir, { out }, { rolledBack = true }) { dest ->
            repeat(129) { dest.write(block) }
        }
        assertEquals(129 * block.size, out.size())
        assertArrayEquals(block, out.toByteArray().takeLast(block.size).toByteArray())
        assertFalse(rolledBack)
        assertTrue(dir.listFiles()!!.isEmpty())
    }

    @Test fun producerFailureDoesNotOpenDocumentAndRepairsPlaceholder() = runBlocking {
        val dir = folder.newFolder()
        var opened = false
        var rolledBack = false
        val error = runCatching {
            writeScientificDocument(dir, { opened = true; ByteArrayOutputStream() }, { rolledBack = true }) {
                it.write(1)
                throw IOException("test producer failure")
            }
        }.exceptionOrNull()
        assertTrue(error is IOException)
        assertFalse(opened)
        assertTrue(rolledBack)
        assertTrue(dir.listFiles()!!.isEmpty())
    }

    @Test fun providerCopyFailureSurvivesOptionalCleanupFailure() = runBlocking {
        val dir = folder.newFolder()
        var attempted = false
        val error = runCatching {
            writeScientificDocument(dir, {
                object : OutputStream() {
                    override fun write(b: Int) { throw IOException("fake full destination") }
                }
            }, {
                attempted = true
                throw UnsupportedOperationException("fake cleanup unsupported")
            }) { it.write(byteArrayOf(1, 2)) }
        }.exceptionOrNull()
        assertEquals("fake full destination", error?.message)
        assertTrue(attempted)
        assertEquals("fake cleanup unsupported", error?.suppressed?.single()?.message)
        assertTrue(dir.listFiles()!!.isEmpty())
    }
}
