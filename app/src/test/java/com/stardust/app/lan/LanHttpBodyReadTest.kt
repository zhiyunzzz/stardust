package com.stardust.app.lan

import com.stardust.app.data.local.entity.CategoryEntity
import com.stardust.app.data.local.entity.StarEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.ServerSocket
import java.net.Socket

class LanHttpBodyReadTest {
    @Test
    fun loginWithKeepAliveAndDeclaredLengthRespondsWithoutClientClosing() {
        val authManager = LanAuthManager(nowMillis = { 1_000L })
        withServer(authManager) { server ->
            val body = """{"pin":"${authManager.currentPin}"}""".toByteArray()
            Socket("127.0.0.1", server.port).use { socket ->
                socket.soTimeout = 3_000
                writeRequest(
                    socket = socket,
                    path = "/api/auth/login",
                    headers = mapOf(
                        "Host" to "127.0.0.1:${server.port}",
                        "Origin" to "http://127.0.0.1:${server.port}",
                        "Content-Type" to "application/json",
                        "Content-Length" to body.size.toString(),
                    ),
                    body = body,
                )
                val response = readResponse(socket)
                assertEquals(200, response.status)
                assertTrue(response.body.contains("\"authenticated\":true"))
                assertTrue(
                    response.headers.getValue("set-cookie").startsWith("stardust_lan_session="),
                )
            }
        }
    }

    @Test
    fun loginWithoutContentLengthIsRejectedImmediately() {
        assertBodyRejected(
            rawHead = "POST /api/auth/login HTTP/1.1",
            expectedStatus = 411,
            expectedError = "LENGTH_REQUIRED",
        )
    }

    @Test
    fun oversizedDeclaredBodyIsRejectedBeforeReading() {
        assertBodyRejected(
            rawHead = "POST /api/auth/login HTTP/1.1",
            extraHeaders = listOf("Content-Length: 131073"),
            expectedStatus = 413,
            expectedError = "PAYLOAD_TOO_LARGE",
        )
    }

    private fun assertBodyRejected(
        rawHead: String,
        expectedStatus: Int,
        expectedError: String,
        extraHeaders: List<String> = emptyList(),
    ) {
        val authManager = LanAuthManager(nowMillis = { 1_000L })
        withServer(authManager) { server ->
            Socket("127.0.0.1", server.port).use { socket ->
                socket.soTimeout = 3_000
                val headers = buildList {
                    add("Host: 127.0.0.1:${server.port}")
                    add("Origin: http://127.0.0.1:${server.port}")
                    addAll(extraHeaders)
                }.joinToString("\r\n")
                val request = "$rawHead\r\n$headers\r\n\r\n".toByteArray()
                socket.getOutputStream().apply {
                    write(request)
                    flush()
                }
                val response = readResponse(socket)
                assertEquals(expectedStatus, response.status)
                assertTrue(response.body.contains("\"error\":\"$expectedError\""))
            }
        }
    }

    private fun withServer(authManager: LanAuthManager, block: (RunningLanServer) -> Unit) {
        val basePort = ServerSocket(0).use { it.localPort }
        val service = LanStarMutationService(
            store = UnusedLanStarStore(),
            nowMillis = { 1_000L },
        )
        val bound = LanHttpServer.start(
            bindAddress = "127.0.0.1",
            ports = basePort..(basePort + 8).coerceAtMost(65_535),
            authManager = authManager,
            mutationService = service,
        ) as PortBindResult.Bound
        try {
            block(bound.value)
        } finally {
            bound.value.stop(gracePeriodMillis = 50L, timeoutMillis = 500L)
        }
    }

    private fun writeRequest(socket: Socket, path: String, headers: Map<String, String>, body: ByteArray) {
        val head = buildString {
            append("POST ").append(path).append(" HTTP/1.1\r\n")
            headers.forEach { (name, value) -> append(name).append(": ").append(value).append("\r\n") }
            append("\r\n")
        }
        socket.getOutputStream().apply {
            write(head.toByteArray())
            write(body)
            flush()
        }
    }

    private fun readResponse(socket: Socket): HttpResponse {
        val input = socket.getInputStream()
        val statusLine = readLine(input)
        val status = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: error("bad status: $statusLine")
        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = readLine(input)
            if (line.isEmpty()) break
            val separator = line.indexOf(':')
            if (separator > 0) {
                headers[line.substring(0, separator).trim().lowercase()] = line.substring(separator + 1).trim()
            }
        }
        val length = headers["content-length"]?.toIntOrNull() ?: 0
        val bytes = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(bytes, offset, length - offset)
            if (read < 0) break
            offset += read
        }
        return HttpResponse(status, headers, bytes.copyOf(offset).toString(Charsets.UTF_8))
    }

    private fun readLine(input: InputStream): String {
        val out = ByteArrayOutputStream()
        while (true) {
            val byte = input.read()
            require(byte >= 0) { "unexpected EOF" }
            if (byte == '\n'.code) break
            if (byte != '\r'.code) out.write(byte)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private data class HttpResponse(
        val status: Int,
        val headers: Map<String, String>,
        val body: String,
    )

    private class UnusedLanStarStore : LanStarStore {
        override suspend fun getAllStars(): List<StarEntity> = emptyList()
        override suspend fun getStarById(id: String): StarEntity? = null
        override suspend fun getAllCategories(): List<CategoryEntity> = emptyList()
        override suspend fun createStar(req: LanCreateStarRequest, id: String, now: Long): LanMutationResult<StarEntity> =
            error("not used")
        override suspend fun updateStar(id: String, req: LanUpdateStarRequest, now: Long): LanMutationResult<StarEntity> =
            error("not used")
        override suspend fun moveStar(id: String, req: LanMoveStarRequest, now: Long): LanMutationResult<StarEntity> =
            error("not used")
        override suspend fun reigniteStar(id: String, req: LanReigniteRequest, now: Long): LanMutationResult<StarEntity> =
            error("not used")
        override suspend fun deleteStar(id: String, req: LanDeleteStarRequest, now: Long): LanMutationResult<LanDeleteOutcome> =
            error("not used")
    }
}
