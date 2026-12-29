package com.synthesis.service

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

data class AlpacaTelescopeStatus(
    val isConnected: Boolean,
    val isSlewing: Boolean?,
    val isTracking: Boolean?,
    val rightAscensionHours: Double?,
    val declinationDegrees: Double?,
    val altitudeDegrees: Double?,
    val azimuthDegrees: Double?,
    val errorMessage: String? = null,
    val raReadAtMs: Long? = null,
    val decReadAtMs: Long? = null,
    val altReadAtMs: Long? = null,
    val azReadAtMs: Long? = null,
    val slewingReadAtMs: Long? = null,
    val trackingReadAtMs: Long? = null,
    val isAtomicSnapshot: Boolean = false
)

interface AlpacaHttpTransport {
    fun executeGet(urlStr: String): JSONObject
    fun executePut(urlStr: String, urlEncodedBody: String): JSONObject
}

class HttpUrlConnectionAlpacaTransport : AlpacaHttpTransport {
    override fun executeGet(urlStr: String): JSONObject {
        val conn = (URI(urlStr).toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = 3000
            readTimeout = 3000
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val text = BufferedReader(InputStreamReader(stream)).use { it.readText() }
            AlpacaTelescopeService.parseHttpAlpacaJson(code, text, "GET $urlStr")
        } finally {
            conn.disconnect()
        }
    }

    override fun executePut(urlStr: String, urlEncodedBody: String): JSONObject {
        val conn = (URI(urlStr).toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            doOutput = true
            instanceFollowRedirects = false
            connectTimeout = 3000
            readTimeout = 3000
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        return try {
            OutputStreamWriter(conn.outputStream).use { writer ->
                writer.write(urlEncodedBody)
                writer.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val text = BufferedReader(InputStreamReader(stream)).use { it.readText() }
            AlpacaTelescopeService.parseHttpAlpacaJson(code, text, "PUT $urlStr")
        } finally {
            conn.disconnect()
        }
    }
}

/**
 * Native ASCOM Alpaca REST API v1 Client.
 * Connects directly over WiFi/LAN to ASCOM Alpaca telescope drivers (ASCOM Remote,
 * INDI-Alpaca, or embedded OnStep Alpaca controllers).
 */
@Singleton
class AlpacaTelescopeService @Inject constructor() {

    companion object {
        /**
         * SYN-535: Verify HTTP 2xx strictly BEFORE parsing JSON so HTTP 500 with {"ErrorNumber":0}
         * is always rejected.
         */
        fun parseHttpAlpacaJson(statusCode: Int, responseBody: String, context: String = "Alpaca"): JSONObject {
            if (statusCode !in 200..299) {
                throw IllegalStateException("HTTP $statusCode from $context: ${responseBody.take(240)}")
            }
            return JSONObject(responseBody)
        }

        /**
         * A hostname or IP uses the traditional Alpaca HTTP transport where platform policy
         * permits it. The same field accepts an explicit HTTPS endpoint using Android's normal
         * certificate and hostname verification. Ports belong in the separate port field.
         */
        internal fun telescopeEndpoint(address: String, port: Int, deviceNumber: Int): URI {
            require(port in 1..65535 && deviceNumber >= 0) { "Invalid Alpaca port or device number" }
            val raw = address.trim()
            val parsed = URI(if ("://" in raw) raw else "http://$raw")
            val scheme = parsed.scheme?.lowercase(java.util.Locale.ROOT)
            require(
                scheme in setOf("http", "https") &&
                    parsed.host != null && parsed.port == -1 && parsed.rawUserInfo == null &&
                    (parsed.rawPath.isNullOrEmpty() || parsed.rawPath == "/") &&
                    parsed.rawQuery == null && parsed.rawFragment == null
            ) { "Enter only an Alpaca host (or https://host) and specify the port separately" }
            return URI(scheme, null, parsed.host, port, "/api/v1/telescope/$deviceNumber", null, null)
        }

        fun isValidRightAscensionHours(ra: Double): Boolean = ra.isFinite() && ra >= 0.0 && ra < 24.0
        fun isValidDeclinationDegrees(dec: Double): Boolean = dec.isFinite() && dec in -90.0..90.0
        fun isValidAltitudeDegrees(alt: Double): Boolean = alt.isFinite() && alt in -90.0..90.0
        fun isValidAzimuthDegrees(az: Double): Boolean = az.isFinite() && az >= 0.0 && az < 360.0
    }

    internal var transport: AlpacaHttpTransport = HttpUrlConnectionAlpacaTransport()
    internal var clockMs: () -> Long = { System.currentTimeMillis() }

    private val clientTransactionId = AtomicInteger(1)

    private fun nextTxId(): Int = clientTransactionId.getAndIncrement()

    /**
     * SYN-530 & SYN-536: Validates ErrorNumber == 0 and correlates ClientTransactionID when present.
     */
    private fun isValidAlpacaOk(response: JSONObject?, expectedTxId: Int, requireEcho: Boolean = false): Boolean {
        if (response == null) return false
        if ((response.opt("ErrorNumber") as? Number)?.toString() != "0") return false
        val tx = response.opt("ClientTransactionID")
        if (tx == null || tx == JSONObject.NULL) return !requireEcho
        if ((tx as? Number)?.toString() != expectedTxId.toString()) return false
        return true
    }

    /**
     * SYN-530 & SYN-532: Reads a Boolean Value ONLY when ErrorNumber==0, ClientTransactionID matches,
     * and the JSON Value key is explicitly present as a Boolean. Returns null (unknown) otherwise.
     */
    private fun readCheckedBooleanValue(response: JSONObject?, expectedTxId: Int, requireEcho: Boolean = false): Boolean? {
        if (!isValidAlpacaOk(response, expectedTxId, requireEcho)) return null
        val resp = response ?: return null
        if (!resp.has("Value") || resp.isNull("Value")) return null
        val raw = resp.opt("Value")
        return raw as? Boolean
    }

    /**
     * SYN-530 & SYN-531: Reads a Double Value ONLY when ErrorNumber==0, ClientTransactionID matches,
     * Value is present & finite, and passes the physical domain validator.
     */
    private fun readCheckedDoubleValue(
        response: JSONObject?,
        expectedTxId: Int,
        domainValidator: (Double) -> Boolean
    ): Double? {
        if (!isValidAlpacaOk(response, expectedTxId)) return null
        val resp = response ?: return null
        if (!resp.has("Value") || resp.isNull("Value")) return null
        val raw = (resp.opt("Value") as? Number)?.toDouble() ?: return null
        return raw.takeIf { it.isFinite() && domainValidator(it) }
    }

    suspend fun getConnected(host: String, port: Int = 11123, deviceNumber: Int = 0): Boolean = withContext(Dispatchers.IO) {
        val txId = nextTxId()
        val endpoint = "${telescopeEndpoint(host, port, deviceNumber)}/connected?ClientID=1&ClientTransactionID=$txId"
        val response = executeGet(endpoint)
        readCheckedBooleanValue(response, txId) == true
    }

    suspend fun setConnected(host: String, port: Int = 11123, deviceNumber: Int = 0, connected: Boolean): Boolean = withContext(Dispatchers.IO) {
        val txId = nextTxId()
        val endpoint = "${telescopeEndpoint(host, port, deviceNumber)}/connected"
        val body = "Connected=$connected&ClientID=1&ClientTransactionID=$txId"
        val response = executePut(endpoint, body)
        isValidAlpacaOk(response, txId)
    }

    suspend fun getStatus(host: String, port: Int = 11123, deviceNumber: Int = 0): AlpacaTelescopeStatus = withContext(Dispatchers.IO) {
        try {
            val base = telescopeEndpoint(host, port, deviceNumber)
            val connTxId = nextTxId()
            val connResp = executeGet("$base/connected?ClientID=1&ClientTransactionID=$connTxId")
            val isConn = readCheckedBooleanValue(connResp, connTxId) == true

            if (!isConn) {
                return@withContext AlpacaTelescopeStatus(
                    isConnected = false,
                    isSlewing = null,
                    isTracking = null,
                    rightAscensionHours = null,
                    declinationDegrees = null,
                    altitudeDegrees = null,
                    azimuthDegrees = null,
                    isAtomicSnapshot = false
                )
            }

            val warnings = mutableListOf<String>()

            val raTxId = nextTxId()
            val raResp = runCatching { executeGet("$base/rightascension?ClientID=1&ClientTransactionID=$raTxId") }.getOrNull()
            val raReadAt = clockMs()
            val raVal = readCheckedDoubleValue(raResp, raTxId, ::isValidRightAscensionHours)
            if (raVal == null) warnings.add("RA invalid/out-of-range or ErrorNumber!=0")

            val decTxId = nextTxId()
            val decResp = runCatching { executeGet("$base/declination?ClientID=1&ClientTransactionID=$decTxId") }.getOrNull()
            val decReadAt = clockMs()
            val decVal = readCheckedDoubleValue(decResp, decTxId, ::isValidDeclinationDegrees)
            if (decVal == null) warnings.add("Dec invalid/out-of-range or ErrorNumber!=0")

            val altTxId = nextTxId()
            val altResp = runCatching { executeGet("$base/altitude?ClientID=1&ClientTransactionID=$altTxId") }.getOrNull()
            val altReadAt = clockMs()
            val altVal = readCheckedDoubleValue(altResp, altTxId, ::isValidAltitudeDegrees)
            if (altVal == null) warnings.add("Alt invalid/out-of-range or ErrorNumber!=0")

            val azTxId = nextTxId()
            val azResp = runCatching { executeGet("$base/azimuth?ClientID=1&ClientTransactionID=$azTxId") }.getOrNull()
            val azReadAt = clockMs()
            val azVal = readCheckedDoubleValue(azResp, azTxId, ::isValidAzimuthDegrees)
            if (azVal == null) warnings.add("Az invalid/out-of-range or ErrorNumber!=0")

            val slewTxId = nextTxId()
            val slewResp = runCatching { executeGet("$base/slewing?ClientID=1&ClientTransactionID=$slewTxId") }.getOrNull()
            val slewReadAt = clockMs()
            val slewVal = readCheckedBooleanValue(slewResp, slewTxId)
            if (slewVal == null) warnings.add("Slewing unavailable or invalid")

            val trackTxId = nextTxId()
            val trackResp = runCatching { executeGet("$base/tracking?ClientID=1&ClientTransactionID=$trackTxId") }.getOrNull()
            val trackReadAt = clockMs()
            val trackVal = readCheckedBooleanValue(trackResp, trackTxId)
            if (trackVal == null) warnings.add("Tracking unavailable or invalid")

            AlpacaTelescopeStatus(
                isConnected = true,
                isSlewing = slewVal,
                isTracking = trackVal,
                rightAscensionHours = raVal,
                declinationDegrees = decVal,
                altitudeDegrees = altVal,
                azimuthDegrees = azVal,
                errorMessage = warnings.takeIf { it.isNotEmpty() }?.joinToString("; "),
                raReadAtMs = raReadAt.takeIf { raVal != null },
                decReadAtMs = decReadAt.takeIf { decVal != null },
                altReadAtMs = altReadAt.takeIf { altVal != null },
                azReadAtMs = azReadAt.takeIf { azVal != null },
                slewingReadAtMs = slewReadAt.takeIf { slewVal != null },
                trackingReadAtMs = trackReadAt.takeIf { trackVal != null },
                isAtomicSnapshot = false
            )
        } catch (e: Exception) {
            AlpacaTelescopeStatus(
                isConnected = false,
                isSlewing = null,
                isTracking = null,
                rightAscensionHours = null,
                declinationDegrees = null,
                altitudeDegrees = null,
                azimuthDegrees = null,
                errorMessage = e.message,
                isAtomicSnapshot = false
            )
        }
    }

    suspend fun slewToCoordinates(
        host: String,
        port: Int = 11123,
        deviceNumber: Int = 0,
        raHours: Double,
        decDegrees: Double
    ): Boolean = withContext(Dispatchers.IO) {
        // SYN-534: Local coordinate domain validation BEFORE sending any HTTP command
        if (!isValidRightAscensionHours(raHours) || !isValidDeclinationDegrees(decDegrees)) {
            return@withContext false
        }
        val txId = nextTxId()
        val endpoint = "${telescopeEndpoint(host, port, deviceNumber)}/slewtocoordinatesasync"
        val body = "RightAscension=$raHours&Declination=$decDegrees&ClientID=1&ClientTransactionID=$txId"
        val response = executePut(endpoint, body)
        isValidAlpacaOk(response, txId, requireEcho = true)
    }

    /**
     * Official ASCOM Alpaca v1 emergency stop endpoint: PUT /api/v1/telescope/{device}/abortslew
     */
    suspend fun abortSlew(host: String, port: Int = 11123, deviceNumber: Int = 0): Boolean = withContext(Dispatchers.IO) {
        val txId = nextTxId()
        val endpoint = "${telescopeEndpoint(host, port, deviceNumber)}/abortslew"
        val body = "ClientID=1&ClientTransactionID=$txId"
        val response = executePut(endpoint, body)
        isValidAlpacaOk(response, txId, requireEcho = true)
    }

    /** Backwards-compatible alias delegating to official ASCOM Alpaca /abortslew endpoint. */
    suspend fun abortPosition(host: String, port: Int = 11123, deviceNumber: Int = 0): Boolean =
        abortSlew(host, port, deviceNumber)

    suspend fun parkMount(host: String, port: Int = 11123, deviceNumber: Int = 0): Boolean = withContext(Dispatchers.IO) {
        val txId = nextTxId()
        val endpoint = "${telescopeEndpoint(host, port, deviceNumber)}/park"
        val body = "ClientID=1&ClientTransactionID=$txId"
        val response = executePut(endpoint, body)
        isValidAlpacaOk(response, txId, requireEcho = true)
    }

    suspend fun getAtPark(host: String, port: Int = 11123, deviceNumber: Int = 0): Boolean? =
        getBooleanState(host, port, deviceNumber, "atpark")

    suspend fun getSlewing(host: String, port: Int = 11123, deviceNumber: Int = 0): Boolean? =
        getBooleanState(host, port, deviceNumber, "slewing")

    suspend fun getTracking(host: String, port: Int = 11123, deviceNumber: Int = 0): Boolean? =
        getBooleanState(host, port, deviceNumber, "tracking")

    private suspend fun getBooleanState(host: String, port: Int, deviceNumber: Int, name: String): Boolean? = withContext(Dispatchers.IO) {
        val txId = nextTxId()
        val endpoint = "${telescopeEndpoint(host, port, deviceNumber)}/$name?ClientID=1&ClientTransactionID=$txId"
        readCheckedBooleanValue(executeGet(endpoint), txId, requireEcho = true)
    }

    suspend fun setTracking(host: String, port: Int = 11123, deviceNumber: Int = 0, tracking: Boolean): Boolean = withContext(Dispatchers.IO) {
        val txId = nextTxId()
        val endpoint = "${telescopeEndpoint(host, port, deviceNumber)}/tracking"
        val body = "Tracking=$tracking&ClientID=1&ClientTransactionID=$txId"
        val response = executePut(endpoint, body)
        isValidAlpacaOk(response, txId, requireEcho = true)
    }

    private fun executeGet(urlStr: String): JSONObject = transport.executeGet(urlStr)

    private fun executePut(urlStr: String, urlEncodedBody: String): JSONObject = transport.executePut(urlStr, urlEncodedBody)
}
