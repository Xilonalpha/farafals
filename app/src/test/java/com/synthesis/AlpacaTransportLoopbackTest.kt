package com.synthesis

import com.synthesis.service.AlpacaTelescopeService
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AlpacaTransportLoopbackTest {
    @Test fun endpointSeparatesAuthorityFromPathAndPreservesTls() {
        assertEquals(
            "https://scope.example.org:443/api/v1/telescope/2",
            AlpacaTelescopeService.telescopeEndpoint("https://scope.example.org", 443, 2).toASCIIString()
        )
        assertEquals(
            "http://[::1]:11123/api/v1/telescope/0",
            AlpacaTelescopeService.telescopeEndpoint("[::1]", 11123, 0).toASCIIString()
        )
        listOf("https://user@scope.example.org", "scope.example.org:80", "scope.example.org/path",
            "scope.example.org?x=1", "scope.example.org#host", "ftp://scope.example.org").forEach { host ->
            assertTrue(host, runCatching { AlpacaTelescopeService.telescopeEndpoint(host, 443, 0) }.isFailure)
        }
    }

    @Test fun productionTransportUsesOfficialMethodsAndDoesNotTreatRedirectAsConfirmation() = runBlocking {
        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 5_000 }
        val executor = Executors.newSingleThreadExecutor()
        val captured = executor.submit<List<Pair<String, Map<String, String>>>> {
            List(5) {
                server.accept().use { socket ->
                    socket.soTimeout = 3_000
                    val input = socket.getInputStream().bufferedReader(StandardCharsets.US_ASCII)
                    val request = input.readLine().orEmpty().split(' ')
                    check(request.size == 3)
                    val headers = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                    val length = headers.firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                        ?.substringAfter(':')?.trim()?.toInt() ?: 0
                    val body = CharArray(length)
                    var read = 0
                    while (read < length) {
                        val n = input.read(body, read, length - read)
                        check(n > 0)
                        read += n
                    }
                    val verb = request[0]
                    val url = request[1]
                    check(url.startsWith("/api/v1/telescope/2/"))
                    val command = url.substringBefore('?').substringAfterLast('/')
                    val encoded = if (verb == "PUT") String(body) else url.substringAfter('?', "")
                    val fields = encoded.split('&').filter { '=' in it }.associate {
                        val (k, v) = it.split('=', limit = 2)
                        k to URLDecoder.decode(v, "UTF-8")
                    }
                    val tx = fields["ClientTransactionID"]?.toIntOrNull() ?: -1
                    val value = if (verb == "GET") ",\"Value\":true" else ""
                    val payload = if (command == "park") "" else
                        """{"ClientTransactionID":$tx,"ServerTransactionID":1,"ErrorNumber":0,"ErrorMessage":""$value}"""
                    val data = payload.toByteArray(StandardCharsets.US_ASCII)
                    val status = if (command == "park") "302 Found\r\nLocation: /other" else "200 OK"
                    val reply = "HTTP/1.1 $status\r\nContent-Type: application/json\r\nContent-Length: ${data.size}\r\nConnection: close\r\n\r\n"
                    socket.getOutputStream().apply {
                        write(reply.toByteArray(StandardCharsets.US_ASCII))
                        write(data)
                        flush()
                    }
                    "$verb $command" to fields
                }
            }
        }
        try {
            val client = AlpacaTelescopeService()
            val host = "127.0.0.1"
            val port = server.localPort
            assertTrue(client.getConnected(host, port, 2))
            assertTrue(client.setConnected(host, port, 2, true))
            assertTrue(client.slewToCoordinates(host, port, 2, 12.5, -12.0))
            assertTrue(client.abortSlew(host, port, 2))
            assertTrue(runCatching { client.parkMount(host, port, 2) }.exceptionOrNull()?.message?.contains("HTTP 302") == true)
            assertFalse(client.slewToCoordinates(host, port, 2, 24.0, 0.0))
            val requests = captured.get(5, TimeUnit.SECONDS)
            assertEquals(listOf("GET connected", "PUT connected", "PUT slewtocoordinatesasync", "PUT abortslew", "PUT park"),
                requests.map { it.first })
            assertEquals("true", requests[1].second["Connected"])
            assertEquals("12.5", requests[2].second["RightAscension"])
            assertEquals("-12.0", requests[2].second["Declination"])
            assertEquals(listOf("1", "2", "3", "4", "5"), requests.map { it.second["ClientTransactionID"] })
        } finally {
            server.close()
            executor.shutdownNow()
        }
    }
}
