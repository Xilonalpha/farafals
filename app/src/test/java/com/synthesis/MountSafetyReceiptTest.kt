package com.synthesis

import com.synthesis.service.AlpacaHttpTransport
import com.synthesis.service.AlpacaTelescopeService
import com.synthesis.service.MountCoordinateSafety
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MountSafetyReceiptTest {
    @Test fun syntaxNeverReinterpretsDamagedSeparatorsOrInvalidLimits() {
        for (invalid in listOf("24", "24:00:00", "12::30", "12m30h", "12h 30s", "12h30m60s", "12.5:15", "NaN", "12:30:")) {
            assertNull(invalid, MountCoordinateSafety.rightAscensionHours(invalid))
        }
        for (invalid in listOf("90:00:01", "-45::30", "- -45", "+Infinity", "-45m30d", "+99", "2.5 0 0")) {
            assertNull(invalid, MountCoordinateSafety.declinationDegrees(invalid))
        }
        assertEquals(12.5, MountCoordinateSafety.rightAscensionHours("12h30m00s")!!, 0.0)
        assertEquals(12.5, MountCoordinateSafety.rightAscensionHours("12:30")!!, 0.0)
        assertEquals(-45.5, MountCoordinateSafety.declinationDegrees("−45° 30′ 00″")!!, 0.0)
        assertEquals(90.0, MountCoordinateSafety.declinationDegrees("+90:00:00")!!, 0.0)
    }

    @Test fun alpacaSafetyResponsesMustMatchTransactionAndTypeWithoutCoercion() = runBlocking {
        val alpaca = AlpacaTelescopeService()
        var putCount = 0
        var control = "omitted"
        alpaca.transport = object : AlpacaHttpTransport {
            override fun executePut(urlStr: String, urlEncodedBody: String): JSONObject {
                putCount++
                return receipt(urlEncodedBody.substringAfter("ClientTransactionID=").toInt())
            }
            override fun executeGet(urlStr: String): JSONObject =
                receipt(urlStr.substringAfter("ClientTransactionID=").toInt()).put(
                    "Value", if (control == "stringState") "false" else false
                )
            private fun receipt(tx: Int) = JSONObject().put("ErrorNumber", when (control) {
                "fraction" -> 0.1
                "stringError" -> "0"
                else -> 0
            }).also {
                when (control) {
                    "omitted" -> Unit
                    "wrong" -> it.put("ClientTransactionID", tx+1)
                    "stringTx" -> it.put("ClientTransactionID", tx.toString())
                    else -> it.put("ClientTransactionID", tx)
                }
            }
        }
        assertFalse(alpaca.slewToCoordinates("synthetic.invalid", raHours = 24.0, decDegrees = 0.0))
        assertEquals(0, putCount)
        for (problem in listOf("omitted", "wrong", "stringTx", "fraction", "stringError")) {
            control = problem
            assertFalse(problem, alpaca.abortSlew("synthetic.invalid"))
            assertNull(problem, alpaca.getSlewing("synthetic.invalid"))
        }
        control = "stringState"
        assertNull(alpaca.getSlewing("synthetic.invalid"))
        control = "ok"
        assertTrue(alpaca.abortSlew("synthetic.invalid"))
        assertEquals(false, alpaca.getSlewing("synthetic.invalid"))
        Unit
    }
}
