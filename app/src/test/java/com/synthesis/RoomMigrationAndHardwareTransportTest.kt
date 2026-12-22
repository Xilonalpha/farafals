package com.synthesis

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.synthesis.data.local.SynthesisDatabase
import com.synthesis.service.AlpacaHttpTransport
import com.synthesis.service.AlpacaTelescopeService
import com.synthesis.service.CelestronNexStarDriverService
import com.synthesis.service.NexStarConnectionMode
import com.synthesis.service.NexStarTrackingMode
import com.synthesis.service.TelescopeMotorControlService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Robolectric regression suite covering:
 * - SYN-125: Non-destructive Room SQLite v7 -> v8 upgrade preserving pre-existing rows & creating index
 * - SYN-144, SYN-145, SYN-147: ASCOM Alpaca REST transport abortSlew, park+atpark, tracking
 * - SYN-299..SYN-306: Celestron NexStar hardware transport state machine, framing, partial writes & ACKs
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoomMigrationAndHardwareTransportTest {

    // =========================================================================
    // SYN-125: Non-destructive Room SQLite v7 -> v8 migration test
    // =========================================================================

    @Test
    fun syn125_roomMigration7To8PreservesPreExistingRowsAndAddsIndex() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val migDbName = "mig_v7_to_v8_${System.nanoTime()}.db"

        // Reconstructed from the historical v7 Kotlin entities.
        val schemaFile = sequenceOf(File("../repair_audit/lot115/v7.sql"),
            File("repair_audit/lot115/v7.sql")).first { it.isFile }
        val v7TableDdl = schemaFile.readText().split(';').map { it.trim() }.filter { it.isNotEmpty() }
        // 2. Build a real on-disk SQLite v7 database WITHOUT index_observations_investigationId
        val dbFile: File = context.getDatabasePath(migDbName)
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        val rawV7 = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            v7TableDdl.forEach { ddl -> rawV7.execSQL(ddl) }
            // Insert pre-existing scientific records that MUST survive migration untouched
            rawV7.execSQL(
                """
                INSERT INTO investigations (id, title, query, status, createdAt, updatedAt, sourcesConsulted, anomaliesFound, confidenceScore)
                VALUES ('inv-toi700', 'TOI-700 d Follow-up', 'TIC 150428135', 'ACTIVE', 1700000000000, 1700000100000, 4, 1, 0.91)
                """.trimIndent()
            )
            rawV7.execSQL(
                """
                INSERT INTO observations (id, investigationId, sourceId, sourceName, entity, timestamp, latitude, longitude, altitude, value, unit, expectedValue, deviation, rawData, normalizedData, uncertainty, observationType)
                VALUES ('obs-001', 'inv-toi700', 'MAST', 'TESS SPOC', 'TIC 150428135', 1700000050000, NULL, NULL, NULL, 624.0, 'ppm', 620.0, 4.0, '{"depth":624}', '{"flux":0.999376}', 18.5, 'TRANSIT_PHOTOMETRY')
                """.trimIndent()
            )
            rawV7.version = 7
        } finally {
            rawV7.close()
        }

        // 3. Open the v7 database through Room WITH MIGRATION_7_8 + MIGRATION_8_9 (NO fallbackToDestructiveMigration!)
        val migratedDb = Room.databaseBuilder(context, SynthesisDatabase::class.java, migDbName)
            .addMigrations(SynthesisDatabase.MIGRATION_7_8, SynthesisDatabase.MIGRATION_8_9, SynthesisDatabase.MIGRATION_9_10, SynthesisDatabase.MIGRATION_10_11, SynthesisDatabase.MIGRATION_11_12, SynthesisDatabase.MIGRATION_12_13)
            .allowMainThreadQueries()
            .build()
        try {
            val inv = migratedDb.investigationDao().getById("inv-toi700")
            assertNotNull("Pre-existing investigation row must survive v7->v8->v9 migration", inv)
            assertEquals("TOI-700 d Follow-up", inv!!.title)
            assertEquals("TIC 150428135", inv.query)

            val obsList = migratedDb.observationDao().getByInvestigation("inv-toi700").first()
            assertEquals("Pre-existing observation row must survive v7->v8->v9 migration", 1, obsList.size)
            assertEquals("obs-001", obsList.first().id)
            assertEquals(624.0, obsList.first().value, 1e-6)
            assertNull(obsList.first().timeRole)
            assertNull(obsList.first().coordinateFrame)
            assertNull(obsList.first().reportedUncertainty)
            assertNull(obsList.first().retrievedAtMs)

            // Verify schema version upgraded to 13 and both indexes exist
            val supportDb = migratedDb.openHelper.readableDatabase
            assertEquals(13, supportDb.version)
            assertTrue(supportDb.query("SELECT name FROM sqlite_master WHERE name='legacy_cache_metadata_v7'").use { it.moveToFirst() })
            val indexExists = supportDb.query(
                "SELECT name FROM sqlite_master WHERE type='index' AND name='index_observations_investigationId'"
            ).use { it.moveToFirst() }
            assertTrue("MIGRATION_7_8 must create index_observations_investigationId", indexExists)
            val anomaliesIndexExists = supportDb.query(
                "SELECT name FROM sqlite_master WHERE type='index' AND name='index_anomalies_investigationId'"
            ).use { it.moveToFirst() }
            assertTrue("MIGRATION_8_9 must create index_anomalies_investigationId", anomaliesIndexExists)
        } finally {
            migratedDb.close()
            context.deleteDatabase(migDbName)
        }
    }

    @Test
    fun syn125_missingMigrationThrowsInsteadOfSilentDestructiveWipe() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "no_mig_v7_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        val rawV7 = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        rawV7.version = 7
        rawV7.close()

        val unmigratedDb = Room.databaseBuilder(context, SynthesisDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            var threw = false
            try {
                unmigratedDb.openHelper.writableDatabase
            } catch (e: IllegalStateException) {
                threw = true
            }
            assertTrue("Opening v7 DB without MIGRATION_7_8 must fail loudly, not wipe data", threw)
        } finally {
            unmigratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    // =========================================================================
    // SYN-144, SYN-145, SYN-147: ASCOM Alpaca REST transport mock tests
    // =========================================================================

    private class MockAlpacaTransport(
        private val getHandler: (String) -> JSONObject = { JSONObject("""{"Value":false,"ErrorNumber":0,"ErrorMessage":""}""") },
        private val putHandler: (String, String) -> JSONObject = { _, _ -> JSONObject("""{"ErrorNumber":0,"ErrorMessage":""}""") }
    ) : AlpacaHttpTransport {
        val getUrls = mutableListOf<String>()
        val putCalls = mutableListOf<Pair<String, String>>()

        override fun executeGet(urlStr: String): JSONObject {
            getUrls.add(urlStr)
            return getHandler(urlStr).also { json ->
                if (!json.has("ClientTransactionID")) json.put("ClientTransactionID", urlStr.substringAfter("ClientTransactionID=").toInt())
            }
        }

        override fun executePut(urlStr: String, urlEncodedBody: String): JSONObject {
            putCalls.add(urlStr to urlEncodedBody)
            return putHandler(urlStr, urlEncodedBody).also { json ->
                if (!json.has("ClientTransactionID")) json.put("ClientTransactionID", urlEncodedBody.substringAfter("ClientTransactionID=").toInt())
            }
        }
    }

    @Test
    fun syn144_alpacaEmergencyStopOnlyClearsSlewingWhenErrorNumberZero() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val alpaca = AlpacaTelescopeService()

        // Failure case: Alpaca returns ErrorNumber=1024 -> mount stays slewing & unconfirmed
        val failTransport = MockAlpacaTransport(
            putHandler = { _, _ -> JSONObject("""{"ErrorNumber":1024,"ErrorMessage":"Driver busy"}""") }
        )
        alpaca.transport = failTransport
        val motor = TelescopeMotorControlService(context, alpaca)
        motor.attachAlpacaForTest("192.168.1.50", 11123, 0, initialSlewing = true)

        val failOk = motor.emergencyStopAlpacaAndAwait()
        assertFalse(failOk)
        assertTrue("isSlewing must remain true on unconfirmed abortSlew", motor.telemetry.value.isSlewing)
        assertFalse(motor.telemetry.value.isCommandConfirmed)
        assertEquals("EMERGENCY_HALT_ALPACA_UNCONFIRMED", motor.telemetry.value.lastExecutedCommand)
        assertTrue(failTransport.putCalls.single().first.endsWith("/api/v1/telescope/0/abortslew"))

        // Exception case: network error -> stays slewing & unconfirmed
        alpaca.transport = MockAlpacaTransport(
            putHandler = { _, _ -> throw IllegalStateException("HTTP 500") }
        )
        assertFalse(motor.emergencyStopAlpacaAndAwait())
        assertTrue(motor.telemetry.value.isSlewing)
        assertFalse(motor.telemetry.value.isCommandConfirmed)

        // A command ACK alone never confirms that a previously slewing mount stopped.
        alpaca.transport = MockAlpacaTransport(
            getHandler = { JSONObject("""{"Value":true,"ErrorNumber":0}""") }
        )
        assertFalse(motor.emergencyStopAlpacaAndAwait())
        assertTrue(motor.telemetry.value.isSlewing)
        assertFalse(motor.telemetry.value.isCommandConfirmed)

        // Matching ACK and a separate Slewing=false readback establish only driver-reported idle.
        val okTransport = MockAlpacaTransport(
            putHandler = { _, _ -> JSONObject("""{"ErrorNumber":0,"ErrorMessage":""}""") }
        )
        alpaca.transport = okTransport
        val ok = motor.emergencyStopAlpacaAndAwait()
        assertTrue(ok)
        assertFalse(motor.telemetry.value.isSlewing)
        assertTrue(motor.telemetry.value.isCommandConfirmed)
        assertEquals("EMERGENCY_HALT_ALPACA_CONFIRMED", motor.telemetry.value.lastExecutedCommand)
    }

    @Test
    fun syn145_alpacaParkVerifiesAtParkBeforeMarkingParked() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val alpaca = AlpacaTelescopeService()
        val motor = TelescopeMotorControlService(context, alpaca)
        motor.attachAlpacaForTest("192.168.1.50", 11123, 0, initialSlewing = false, initialTracking = true)

        // Case 1: PUT /park accepted, GET /atpark returns false -> NOT yet parked
        val inProgressTransport = MockAlpacaTransport(
            putHandler = { _, _ -> JSONObject("""{"ErrorNumber":0}""") },
            getHandler = { JSONObject("""{"Value":false,"ErrorNumber":0}""") }
        )
        alpaca.transport = inProgressTransport
        val inProgressOk = motor.parkMountAlpacaAndAwait()
        assertFalse(inProgressOk)
        assertFalse("isParked must remain false until atpark=true", motor.telemetry.value.isParked)
        assertFalse(motor.telemetry.value.isCommandConfirmed)
        assertEquals("PARK_ALPACA_IN_PROGRESS_UNCONFIRMED", motor.telemetry.value.lastExecutedCommand)

        // Case 2: PUT /park accepted AND GET /atpark returns true -> confirmed parked & tracking off
        val confirmedTransport = MockAlpacaTransport(
            putHandler = { _, _ -> JSONObject("""{"ErrorNumber":0}""") },
            getHandler = { JSONObject("""{"Value":true,"ErrorNumber":0}""") }
        )
        alpaca.transport = confirmedTransport
        val confirmedOk = motor.parkMountAlpacaAndAwait()
        assertTrue(confirmedOk)
        assertTrue(motor.telemetry.value.isParked)
        assertFalse(motor.telemetry.value.isTracking)
        assertTrue(motor.telemetry.value.isCommandConfirmed)
        assertEquals("PARK_ALPACA_CONFIRMED", motor.telemetry.value.lastExecutedCommand)
        assertTrue(confirmedTransport.putCalls.single().first.endsWith("/api/v1/telescope/0/park"))
        assertTrue(confirmedTransport.getUrls.single().contains("/api/v1/telescope/0/atpark"))

        // Case 3: PUT /park rejected -> never parked
        alpaca.transport = MockAlpacaTransport(
            putHandler = { _, _ -> JSONObject("""{"ErrorNumber":1035,"ErrorMessage":"Park not supported"}""") }
        )
        assertFalse(motor.parkMountAlpacaAndAwait())
        assertFalse(motor.telemetry.value.isParked)
        assertEquals("PARK_ALPACA_REJECTED", motor.telemetry.value.lastExecutedCommand)
    }

    @Test
    fun syn147_alpacaSetTrackingOnlyMutatesStateOnConfirmedAck() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val alpaca = AlpacaTelescopeService()
        val motor = TelescopeMotorControlService(context, alpaca)
        motor.attachAlpacaForTest("192.168.1.50", 11123, 0, initialTracking = false)

        // Failure: leaves isTracking=false unchanged
        alpaca.transport = MockAlpacaTransport(
            putHandler = { _, _ -> JSONObject("""{"ErrorNumber":1025,"ErrorMessage":"Not connected"}""") }
        )
        assertFalse(motor.setTrackingAlpacaAndAwait(true))
        assertFalse("isTracking must not mutate on Alpaca failure", motor.telemetry.value.isTracking)
        assertFalse(motor.telemetry.value.isCommandConfirmed)

        // An ACK is not sufficient; the GET must return the actual requested state.
        var tracking = false
        val okTransport = MockAlpacaTransport(
            putHandler = { _, body ->
                tracking = body.startsWith("Tracking=true")
                JSONObject("""{"ErrorNumber":0,"ErrorMessage":""}""")
            },
            getHandler = { JSONObject().put("ErrorNumber", 0).put("Value", tracking) }
        )
        alpaca.transport = okTransport
        assertTrue(motor.setTrackingAlpacaAndAwait(true))
        assertTrue(motor.telemetry.value.isTracking)
        assertTrue(motor.telemetry.value.isCommandConfirmed)
        assertTrue(okTransport.putCalls.single().first.endsWith("/api/v1/telescope/0/tracking"))
        assertTrue(okTransport.putCalls.single().second.startsWith("Tracking=true"))

        // Success disabling tracking
        assertTrue(motor.setTrackingAlpacaAndAwait(false))
        assertFalse(motor.telemetry.value.isTracking)
        assertTrue(motor.telemetry.value.isCommandConfirmed)
    }

    // =========================================================================
    // SYN-299..SYN-306: Celestron NexStar hardware mock transport tests
    // =========================================================================

    private class ScriptedNexStarTransport(
        private val onWrite: (ByteArray) -> Int = { it.size },
        private val readChunks: ArrayDeque<ByteArray> = ArrayDeque()
    ) : CelestronNexStarDriverService.NexStarTransport {
        val writtenPayloads = mutableListOf<ByteArray>()

        override fun write(bytes: ByteArray, timeoutMs: Int): Int {
            writtenPayloads.add(bytes.copyOf())
            return onWrite(bytes)
        }

        override fun read(buffer: ByteArray, timeoutMs: Int): Int {
            val next = readChunks.removeFirstOrNull() ?: return 0
            if (next.isEmpty()) return -1
            val n = minOf(next.size, buffer.size)
            System.arraycopy(next, 0, buffer, 0, n)
            return n
        }
    }

    @Test
    fun syn299_nullOrInvalidGotoStatusNeverTreatedAsCompleteAndTriggersCommError() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val driver = CelestronNexStarDriverService(context)
        // Return garbage/no-data on every 'L' poll
        val transport = ScriptedNexStarTransport(
            readChunks = ArrayDeque(
                listOf(
                    "X#".toByteArray(),
                    "".toByteArray(), // EOF -> null
                    "?#".toByteArray(),
                    "".toByteArray(),
                    "Z#".toByteArray()
                )
            )
        )
        driver.attachMockHardwareForTest(transport, initialSlewing = true)
        driver.maxSlewPollAttempts = 10

        driver.executeHardwareSlewMonitoringLoop(6.0, 45.0, "TOI-700")
        val t = driver.telemetry.value
        assertEquals("COMM_ERROR", t.lastSlewStatus)
        assertFalse(t.isSlewing)
        assertTrue("pointingErrorArcmin must be NaN on COMM_ERROR", t.pointingErrorArcmin.isNaN())
    }

    @Test
    fun syn300_postGotoFreshTelemetryComputesFiniteResidualAndStaleTelemetryYieldsNaN() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Fresh valid 'e' after 'L' -> "0#": 0x40000000 = 6.0h RA, 0x20000000 = +45.0 deg Dec
        val driverOk = CelestronNexStarDriverService(context)
        val okTransport = ScriptedNexStarTransport(
            readChunks = ArrayDeque(
                listOf(
                    "0#".toByteArray(),
                    "40000000,20000000#".toByteArray()
                )
            )
        )
        driverOk.attachMockHardwareForTest(okTransport, initialSlewing = true)
        driverOk.executeHardwareSlewMonitoringLoop(6.0, 45.0, "Vega")
        assertEquals("COMPLETED_VERIFIED", driverOk.telemetry.value.lastSlewStatus)
        assertFalse(driverOk.telemetry.value.isSlewing)
        assertTrue(driverOk.telemetry.value.pointingErrorArcmin.isFinite())
        assertEquals(0.0, driverOk.telemetry.value.pointingErrorArcmin, 0.01)

        // 2. Stale/corrupt 'e' after 'L' -> "0#": must NOT use stale coordinates
        val driverStale = CelestronNexStarDriverService(context)
        val staleTransport = ScriptedNexStarTransport(
            readChunks = ArrayDeque(
                listOf(
                    "0#".toByteArray(),
                    "CORRUPT#".toByteArray()
                )
            )
        )
        driverStale.attachMockHardwareForTest(staleTransport, initialSlewing = true)
        driverStale.executeHardwareSlewMonitoringLoop(6.0, 45.0, "Vega")
        assertEquals("COMPLETED_TELEMETRY_STALE", driverStale.telemetry.value.lastSlewStatus)
        assertTrue(driverStale.telemetry.value.pointingErrorArcmin.isNaN())
    }

    @Test
    fun syn301_slewLoopExhaustingAttemptsTransitionsToExplicitTimeout() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val driver = CelestronNexStarDriverService(context)
        // Always still slewing ('1#'), followed by coordinate polls
        val chunks = ArrayDeque<ByteArray>().apply {
            repeat(3) {
                add("1#".toByteArray())
                add("40000000,20000000#".toByteArray())
            }
        }
        driver.attachMockHardwareForTest(ScriptedNexStarTransport(readChunks = chunks), initialSlewing = true)
        driver.maxSlewPollAttempts = 3

        driver.executeHardwareSlewMonitoringLoop(12.0, 30.0, "M31")
        assertEquals("TIMEOUT", driver.telemetry.value.lastSlewStatus)
        assertFalse(driver.telemetry.value.isSlewing)
        assertTrue(driver.telemetry.value.pointingErrorArcmin.isNaN())
    }

    @Test
    fun syn302_setTrackingModeRequiresHashAckBeforeMutatingMode() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val driver = CelestronNexStarDriverService(context)

        // Without '#' ACK -> trackingMode stays OFF and unconfirmed
        driver.attachMockHardwareForTest(
            ScriptedNexStarTransport(readChunks = ArrayDeque(listOf("".toByteArray()))),
            initialTrackingMode = NexStarTrackingMode.OFF
        )
        assertFalse(driver.setTrackingModeHardwareAndAwait(NexStarTrackingMode.EQ_NORTH))
        assertEquals(NexStarTrackingMode.OFF, driver.telemetry.value.trackingMode)
        assertFalse(driver.telemetry.value.trackingModeConfirmed)

        // With '#' ACK -> trackingMode updates to EQ_NORTH and confirmed
        driver.attachMockHardwareForTest(
            ScriptedNexStarTransport(readChunks = ArrayDeque(listOf("#".toByteArray()))),
            initialTrackingMode = NexStarTrackingMode.OFF
        )
        assertTrue(driver.setTrackingModeHardwareAndAwait(NexStarTrackingMode.EQ_NORTH))
        assertEquals(NexStarTrackingMode.EQ_NORTH, driver.telemetry.value.trackingMode)
        assertTrue(driver.telemetry.value.trackingModeConfirmed)
    }

    @Test
    fun syn303_emergencyStopRequiresHashAckToClearSlewingState() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val driver = CelestronNexStarDriverService(context)

        // Missing '#' ACK -> keeps isSlewing=true & HALT_UNCONFIRMED
        driver.attachMockHardwareForTest(
            ScriptedNexStarTransport(readChunks = ArrayDeque(listOf("".toByteArray()))),
            initialSlewing = true
        )
        assertFalse(driver.emergencyStopHardwareAndAwait())
        assertTrue("isSlewing must remain true when 'M' receives no '#' ACK", driver.telemetry.value.isSlewing)
        assertFalse(driver.telemetry.value.emergencyStopConfirmed)
        assertEquals("HALT_UNCONFIRMED", driver.telemetry.value.lastSlewStatus)

        // Acknowledgement but GoTo still in progress -> not a confirmed stop.
        driver.attachMockHardwareForTest(
            ScriptedNexStarTransport(readChunks = ArrayDeque(listOf("#".toByteArray(), "1#".toByteArray()))),
            initialSlewing = true
        )
        assertFalse(driver.emergencyStopHardwareAndAwait())
        assertTrue(driver.telemetry.value.isSlewing)

        // Confirmed '#' ACK and '0#' non-slewing response -> clears isSlewing.
        driver.attachMockHardwareForTest(
            ScriptedNexStarTransport(readChunks = ArrayDeque(listOf("#".toByteArray(), "0#".toByteArray()))),
            initialSlewing = true
        )
        assertTrue(driver.emergencyStopHardwareAndAwait())
        assertFalse(driver.telemetry.value.isSlewing)
        assertTrue(driver.telemetry.value.emergencyStopConfirmed)
        assertEquals("HALTED_CONFIRMED", driver.telemetry.value.lastSlewStatus)
    }

    @Test
    fun syn305_partialOrFailedUsbWriteIsRejected() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val driver = CelestronNexStarDriverService(context)

        // Partial write: 1 of 2 bytes written for 'T', 0x02
        val partialTransport = ScriptedNexStarTransport(
            onWrite = { 1 },
            readChunks = ArrayDeque(listOf("#".toByteArray()))
        )
        driver.attachMockHardwareForTest(partialTransport)
        assertFalse(driver.sendRawNexStarBytes(byteArrayOf('T'.code.toByte(), 0x02), "T 0x02"))
        assertNull(driver.sendBytesWithResponse(byteArrayOf('T'.code.toByte(), 0x02)))

        // Negative write error (-1)
        val errTransport = ScriptedNexStarTransport(onWrite = { -1 })
        driver.attachMockHardwareForTest(errTransport)
        assertFalse(driver.sendRawNexStarBytes(byteArrayOf('M'.code.toByte()), "M"))
        assertNull(driver.sendCommandWithResponse("M"))
    }

    @Test
    fun syn306_fragmentedHashFramingReassemblesAndRejectsUnterminatedPartials() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val driver = CelestronNexStarDriverService(context)

        // Fragmented across 4 reads ending in '#'
        val fragmentedTransport = ScriptedNexStarTransport(
            readChunks = ArrayDeque(
                listOf(
                    "4000".toByteArray(),
                    "0000,".toByteArray(),
                    "2000".toByteArray(),
                    "0000#".toByteArray()
                )
            )
        )
        driver.attachMockHardwareForTest(fragmentedTransport)
        val assembled = driver.sendCommandWithResponse("e")
        assertEquals("40000000,20000000#", assembled)

        // Truncated response missing '#' terminator must return null (never partial garbage)
        val truncatedTransport = ScriptedNexStarTransport(
            readChunks = ArrayDeque(
                listOf(
                    "40000000,".toByteArray(),
                    "20000000".toByteArray()
                )
            )
        )
        driver.attachMockHardwareForTest(truncatedTransport)
        assertNull("Unterminated NexStar response without '#' must be rejected", driver.sendCommandWithResponse("e"))
    }
}
