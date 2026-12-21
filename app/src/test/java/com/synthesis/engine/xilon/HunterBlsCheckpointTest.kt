package com.synthesis.engine.xilon

import com.synthesis.data.remote.api.MastPortalApi
import java.io.File
import java.lang.reflect.Proxy
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HunterBlsCheckpointTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun archivedFitsReplayIsExactlyEqualAcrossRestarts() {
        val api = Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
            arrayOf(MastPortalApi::class.java)) { _, _, _ -> error("offline") } as MastPortalApi
        val engine = TessFitsLightCurveEngine(api, OkHttpClient())
        val fixture = listOf(".", "..").map { File(it, "repair_audit/lot101/sector3.fits") }.first { it.isFile }
        val table = requireNotNull(engine.parseTessFitsLightCurve(fixture.readBytes()))
        val rows = engine.detrendLightCurve(table.times, table.fluxes, table.fluxErrors)
        val grid = 211
        val min = .6
        val max = 18.0
        val file = File(temp.root, "one.bin")
        val key = HunterBlsCheckpoint.identity("sector3", 1, min, max, grid, rows)
        var prefix: TessFitsLightCurveEngine.BlsPrefix? = null
        for (end in listOf(1, 63, 64, 129)) {
            val store = HunterBlsCheckpoint(file)
            val result = engine.scanBoxLeastSquares(rows, min, max, grid, prefix, end,
                { store.save(key, grid, it) })
            assertNull("Partial spectrum must never report a candidate", result)
            prefix = requireNotNull(HunterBlsCheckpoint(file).load(key, grid))
            assertEquals(end, prefix.count)
        }
        val resumed = requireNotNull(engine.scanBoxLeastSquares(rows, min, max, grid, prefix, grid,
            { HunterBlsCheckpoint(file).save(key, grid, it) }))
        val full = engine.runBoxLeastSquares(rows, min, max, grid)
        assertTrue(full.periodogram.isNotEmpty())
        assertEquals(full, resumed)
        val fullySaved = requireNotNull(HunterBlsCheckpoint(file).load(key, grid))
        assertEquals(grid, fullySaved.count)
        assertEquals(full, engine.scanBoxLeastSquares(rows, min, max, grid, fullySaved, grid))
        assertNull(HunterBlsCheckpoint(file).load(
            HunterBlsCheckpoint.identity("different product", 1, min, max, grid, rows), grid))
        assertNull(HunterBlsCheckpoint(file).load(key, grid + 1))
        file.writeBytes(file.readBytes().also { it[66] = (it[66].toInt() xor 1).toByte() })
        assertNull(HunterBlsCheckpoint(file).load(key, grid))
    }
}
