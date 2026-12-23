package com.synthesis.service

import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FitsSummaryPdfInstrumentedTest {
    @Test fun missingMetadataStayUnavailableAndTheGeneratedFileIsARealPdf() {
        val metadata = FitsMetadata(width = 64, height = 48, targetObject = "FITS test")
        val summary = formatFitsSummary(metadata)
        assertTrue(summary.contains("GAIN=N/A | RDNOISE=N/A"))
        assertTrue(summary.contains("EXPTIME: N/A"))
        assertTrue(summary.contains("FITS OBJECT is intended-target metadata; field and measured source identity are unverified."))
        assertFalse(summary.contains("NaN"))
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val file = File.createTempFile("verified-fits-", ".pdf", cache)
        try {
            file.outputStream().use { writeFitsSummaryPdf(metadata, it) }
            assertEquals("%PDF-", file.inputStream().use { val prefix = ByteArray(5); assertEquals(5, it.read(prefix)); String(prefix, Charsets.US_ASCII) })
            PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { renderer ->
                assertEquals(1, renderer.pageCount)
                renderer.openPage(0).use { page -> assertTrue(page.width > 0 && page.height > 0) }
            }
        } finally {
            file.delete()
        }
    }
}
