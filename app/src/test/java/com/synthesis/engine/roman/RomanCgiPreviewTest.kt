package com.synthesis.engine.roman

import java.nio.ByteBuffer
import org.junit.Test
import org.junit.Assert.assertThrows

class RomanCgiPreviewTest {
    @Test fun constructedScaledImagesAndMalformedInput() {
        fun image(cards: List<String>, data: ByteArray = byteArrayOf(0,0,0,1,-1,-1,0,10)): ByteArray {
         val head=(cards+listOf("END")).joinToString(""){it.padEnd(80)}.padEnd(2880).encodeToByteArray()
         return head+data.copyOf(2880)
        }
        val basic=listOf("SIMPLE  = T", "BITPIX  = 16", "NAXIS   = 2", "NAXIS1  = 2", "NAXIS2  = 2", "BSCALE  = 2.5D0", "BZERO   = 3", "BLANK   = -1", "DATE-OBS= '2026-12-01'", "BUNIT   = 'electron/s'")
        val p=RomanCgiFitsPreview.parse(image(basic))
        check(p.hdu==0 && p.height==2 && p.width==2 && p.pixels[0]==3.0 && p.pixels[1]==5.5 && p.pixels[2].isNaN() && p.pixels[3]==28.0 && p.unit=="electron/s" && p.dateObs=="2026-12-01" && p.timeSystem==null)
        val prim=image(listOf("SIMPLE  = T", "BITPIX  = 8", "NAXIS   = 0", "DATE-OBS= '2026-12-01'")).copyOf(2880)
        val ext=image(listOf("XTENSION= 'IMAGE'", "EXTNAME = 'SCI'", "BITPIX  = -32", "NAXIS   = 2", "NAXIS1  = 1", "NAXIS2  = 1", "PCOUNT  = 0", "GCOUNT  = 1"),ByteBuffer.allocate(4).putFloat(1.25f).array())
        val q=RomanCgiFitsPreview.parse(prim+ext)
        check(q.pixels.single()==1.25 && q.hdu==1 && q.dateObs=="2026-12-01")
        for(b in listOf(image(basic).copyOf(2879), image(basic+listOf("NAXIS1  = 3")), image(basic.map { if(it.startsWith("NAXIS1")) "NAXIS1  = 4096" else it }),image(basic.map { if(it.startsWith("NAXIS1")) "NAXIS1  = 100" else it }.map { if(it.startsWith("NAXIS2")) "NAXIS2  = 100" else it }))) check(runCatching { RomanCgiFitsPreview.parse(b) }.isFailure)
        println("ROMAN_CGI_PREVIEW_CONSTRUCTED_FITS_PASS")
    }

    @Test fun rejectsAnUnexpectedRedirect() {
        assertThrows(IllegalArgumentException::class.java) {
            RomanCgiDownload.allowedRedirect("https://mast.stsci.edu.example.org/other?token=fixture")
        }
    }
    @Test fun diskCacheKeepsByteCompatibilityAndRefusesCorruption() {
        val head=listOf("SIMPLE  = T", "BITPIX  = -32", "NAXIS   = 2", "NAXIS1  = 1", "NAXIS2  = 1", "END")
            .joinToString(""){it.padEnd(80)}.padEnd(2880).encodeToByteArray()
        val raw=head+ByteBuffer.allocate(2880).putFloat(4.5f).array()
        val expected=RomanCgiFitsPreview.parse(raw)
        val root=kotlin.io.path.createTempDirectory("roman-disk-test").toFile()
        try {
            var downloads=0
            fun load()=RomanCgiVerifiedCache.loadFile(root,"test.fits",raw.size,{ it.write(raw); downloads++ },
                { source -> RomanCgiFitsPreview.parse(source).also { require(it.sha256==expected.sha256) } },
                { java.time.Instant.parse("2026-12-20T01:00:00Z") })
            check(load().locality=="LIVE")
            val cached=load()
            check(cached.locality=="CACHE" && downloads==1 && cached.image.pixels.contentEquals(expected.pixels))
            val byteReader=RomanCgiVerifiedCache.load(root,"test.fits",raw.size,{ error("verified cache expected") },
                { bytes -> RomanCgiFitsPreview.parse(bytes).also { require(it.sha256==expected.sha256) } },
                { java.time.Instant.parse("2026-12-20T01:00:00Z") })
            check(byteReader.locality=="CACHE" && byteReader.retrievedUtc==cached.retrievedUtc)
            java.io.RandomAccessFile(root.resolve("roman-verified-v2-test.fits"),"rw").use { file ->
                file.seek(40L+2880L)
                file.write(0)
            }
            check(load().locality=="LIVE" && downloads==2)
            java.io.RandomAccessFile(root.resolve("roman-verified-v2-test.fits"),"rw").use { file ->
                file.writeLong(java.time.Instant.parse("2026-12-19T01:00:00Z").toEpochMilli())
            }
            check(load().locality=="LIVE" && downloads==3)
            val legacy=root.resolve("roman-verified-test.fits").apply { writeBytes(raw) }
            val legacyBytes=legacy.readBytes()
            check(load().locality=="CACHE")
            check(legacy.readBytes().contentEquals(legacyBytes))
            check(root.listFiles()!!.none { it.name.endsWith(".partial") })
        } finally { root.deleteRecursively() }
    }
}
