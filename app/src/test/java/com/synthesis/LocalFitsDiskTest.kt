package com.synthesis

import com.synthesis.service.FitsImageParser
import com.synthesis.service.stageLocalFits
import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalFitsDiskTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun stagingAndDiskDecodePreserveScaledPixelsAndBlankWithMultiblockHeader() {
        val cards=listOf("SIMPLE  = T","BITPIX  = 32","NAXIS   = 2","NAXIS1  = 2","NAXIS2  = 1",
            "BSCALE  = 2.0","BLANK   = -9") + List(35){"COMMENT padding"} + "END"
        val header=cards.joinToString(""){it.padEnd(80)}.padEnd(5760).toByteArray(Charsets.US_ASCII)
        val raw=header + ByteBuffer.allocate(8).putInt(16777217).putInt(-9).array()
        val path=temp.newFile()
        assertEquals(raw.size.toLong(),stageLocalFits(raw.inputStream(),path,raw.size))
        val parser=FitsImageParser()
        val a=parser.parseFitsImage(raw)
        val b=parser.parseFitsImage(path)
        assertEquals(a.metadata,parser.parseFitsHeader(path))
        assertEquals(a.metadata,b.metadata)
        assertEquals(33554434.0,b.getPixelDouble(0,0),0.0)
        assertTrue(b.getPixelDouble(1,0).isNaN())
        assertArrayEquals(a.validPixelMask,b.validPixelMask)
        path.writeBytes(raw.dropLast(1).toByteArray())
        assertThrows(IllegalArgumentException::class.java){parser.parseFitsImage(path)}
    }

    @Test fun refusesOversizeAndFalseMagic() {
        val path=temp.newFile()
        assertEquals(-1L,stageLocalFits(ByteArray(3100).inputStream(),path,3000))
        val invalid="SIMPLE  = F / T".padEnd(2880).toByteArray()
        assertEquals(-2L,stageLocalFits(invalid.inputStream(),path,3000))
    }
}
