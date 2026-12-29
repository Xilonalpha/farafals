package com.synthesis.ui.components

import java.io.File
import java.io.OutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Stages a complete artifact before opening a newly picked destination. A provider may
 * refuse rollback, so this is not a claim of atomic writes on arbitrary document providers.
 */
internal suspend fun writeScientificDocument(
    cacheDirectory: File,
    openDestination: () -> OutputStream,
    removeIncompleteDestination: () -> Unit,
    write: suspend (OutputStream) -> Unit,
) {
    val context = currentCoroutineContext()
    var stage: File? = null
    try {
        context.ensureActive()
        val path = File.createTempFile("scientific-export-", ".tmp", cacheDirectory)
        stage = path
        path.outputStream().buffered().use { file ->
            val checked = object : OutputStream() {
                override fun write(b: Int) { context.ensureActive(); file.write(b) }
                override fun write(b: ByteArray, off: Int, len: Int) {
                    context.ensureActive()
                    file.write(b, off, len)
                }
                override fun flush() = file.flush()
            }
            write(checked)
        }
        check(path.length() > 0) { "Empty scientific document" }
        context.ensureActive()
        path.inputStream().buffered().use { input ->
            openDestination().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    context.ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                }
                context.ensureActive()
                output.flush()
            }
        }
    } catch (failure: Exception) {
        try {
            removeIncompleteDestination()
        } catch (cleanupFailure: Exception) {
            if (cleanupFailure !== failure) failure.addSuppressed(cleanupFailure)
        }
        throw failure
    } finally {
        stage?.delete()
    }
}
