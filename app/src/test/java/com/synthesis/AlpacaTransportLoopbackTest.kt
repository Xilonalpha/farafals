package com.synthesis

import com.sun.net.httpserver.HttpServer
import com.synthesis.service.AlpacaTelescopeService
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicInteger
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
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val seen = LinkedBlockingQueue<Pair<String, Map<String, String>>>()
        val redirects = AtomicInteger()
        server.createContext("/other") { exchange ->
            redirects.incrementAndGet()
            exchange.sendResponseHeaders(204, -1)
            exchange.close()
        }
        server.createContext("/api/v1/telescope/2") { exchange ->
            val raw = if (exchange.requestMethod == "PUT") {
                exchange.requestBody.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            } else exchange.requestURI.rawQuery.orEmpty()
            val fields = raw.split('&').filter { '=' in it }.associate {
                val (k, v) = it.split('=', limit = 2)
                k to URLDecoder.decode(v, "UTF-8")
            }
            val path = exchange.requestURI.path.substringAfterLast('/')
            seen.add("${exchange.requestMethod} $path" to fields)
            if (path == "park") {
                exchange.responseHeaders.add("Location", "/other")
                exchange.sendResponseHeaders(302, -1)
                exchange.close()
            } else {
                val tx = fields["ClientTransactionID"]?.toIntOrNull() ?: -1
                val value = if (exchange.requestMethod == "GET") ",\"Value\":true" else ""
                val bytes = """{"ClientTransactionID":$tx,"ServerTransactionID":1,"ErrorNumber":0,"ErrorMessage":""$value}""".toByteArray()
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
        }
        server.start()
        try {
            val client = AlpacaTelescopeService()
            val host = "127.0.0.1"
            val port = server.address.port
            assertTrue(client.getConnected(host, port, 2))
            assertTrue(client.setConnected(host, port, 2, true))
            assertTrue(client.slewToCoordinates(host, port, 2, 12.5, -12.0))
            assertTrue(client.abortSlew(host, port, 2))
            assertTrue(runCatching { client.parkMount(host, port, 2) }.exceptionOrNull()?.message?.contains("HTTP 302") == true)
            assertFalse(client.slewToCoordinates(host, port, 2, 24.0, 0.0))
            assertEquals(0, redirects.get())
            val requests = seen.toList()
            assertEquals(listOf("GET connected", "PUT connected", "PUT slewtocoordinatesasync", "PUT abortslew", "PUT park"),
                requests.map { it.first })
            assertEquals("true", requests[1].second["Connected"])
            assertEquals("12.5", requests[2].second["RightAscension"])
            assertEquals("-12.0", requests[2].second["Declination"])
            assertEquals(listOf("1", "2", "3", "4", "5"), requests.map { it.second["ClientTransactionID"] })
        } finally {
            server.stop(0)
        }
    }
}
