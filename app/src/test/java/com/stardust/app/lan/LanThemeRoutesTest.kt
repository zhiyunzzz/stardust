package com.stardust.app.lan

import com.stardust.app.core.export.JsonValue
import com.stardust.app.core.export.StardustJson
import com.stardust.app.core.theme.ThemeDefaults
import com.stardust.app.core.theme.ThemeFileStore
import com.stardust.app.core.theme.ThemeRepository
import com.stardust.app.core.theme.ThemeTestSupport
import io.ktor.http.ContentType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files

class LanThemeRoutesTest {
    private val defaults = ThemeTestSupport.defaults()

    @Test
    fun themeRoutesRequireSessionAndExposeFourPresets() = withThemeServer { fixture ->
        val anonymous = fixture.request("GET", "/api/theme")
        assertEquals(401, anonymous.status)

        fixture.login()
        val response = fixture.request("GET", "/api/theme", cookie = fixture.cookie)
        assertEquals(200, response.status)
        val body = StardustJson.parse(response.body) as JsonValue.Obj
        assertEquals(0.0, (body.fields["version"] as JsonValue.Num).value, 0.0)
        val presets = (body.fields["presets"] as JsonValue.Arr).items
        assertEquals(4, presets.size)
        val ids = presets.map { ((it as JsonValue.Obj).fields["id"] as JsonValue.Str).value }
        assertEquals(listOf("obsidian", "silverGelatin", "amberObservatory", "nightVision"), ids)
        assertTrue(response.body.contains("\"baseline\""))
    }

    @Test
    fun putUsesOptimisticLockAndResetReturnsToObsidian() = withThemeServer { fixture ->
        fixture.login()
        val baselineJson = StardustJson.stringify(defaults.baseline.toJson())
        val first = fixture.request(
            "PUT", "/api/theme", cookie = fixture.cookie,
            body = """{"expectedVersion":0,"spec":$baselineJson}""",
        )
        assertEquals(200, first.status)
        assertTrue(first.body.contains("\"version\":1"))

        val stale = fixture.request(
            "PUT", "/api/theme", cookie = fixture.cookie,
            body = """{"expectedVersion":0,"spec":$baselineJson}""",
        )
        assertEquals(409, stale.status)
        assertTrue(stale.body.contains("\"error\":\"VERSION_CONFLICT\""))
        assertTrue(stale.body.contains("\"version\":1"))

        val reset = fixture.request(
            "POST", "/api/theme/reset", cookie = fixture.cookie,
            body = """{"expectedVersion":1}""",
        )
        assertEquals(200, reset.status)
        assertTrue(reset.body.contains("\"version\":2"))
        assertTrue(reset.body.contains("\"origin\":\"obsidian\""))
    }

    @Test
    fun resetRequiresJsonVersionAndStaleResetDoesNotWrite() = withThemeServer { fixture ->
        fixture.login()
        val silverJson = StardustJson.stringify(defaults.preset("silverGelatin")!!.spec.toJson())
        val put = fixture.request(
            "PUT", "/api/theme", cookie = fixture.cookie,
            body = """{"expectedVersion":0,"spec":$silverJson}""",
        )
        assertEquals(200, put.status)

        val anonymous = fixture.request("POST", "/api/theme/reset", body = """{"expectedVersion":1}""")
        assertEquals(401, anonymous.status)

        val stale = fixture.request(
            "POST", "/api/theme/reset", cookie = fixture.cookie,
            body = """{"expectedVersion":0}""",
        )
        assertEquals(409, stale.status)
        assertTrue(stale.body.contains("\"error\":\"VERSION_CONFLICT\""))
        assertTrue(stale.body.contains("\"version\":1"))
        assertTrue(stale.body.contains("\"origin\":\"silverGelatin\""))

        val unchanged = fixture.request("GET", "/api/theme", cookie = fixture.cookie)
        assertTrue(unchanged.body.contains("\"version\":1"))
        assertTrue(unchanged.body.contains("\"origin\":\"silverGelatin\""))

        val invalidBodies = listOf(
            "" to 415,
            "{}" to 422,
            "not json" to 422,
            "[]" to 422,
            """{"expectedVersion":-1}""" to 422,
            """{"expectedVersion":"1"}""" to 422,
            """{"expectedVersion":1.5}""" to 422,
            """{"expectedVersion":1,"extra":true}""" to 422,
        )
        for ((body, status) in invalidBodies) {
            val response = fixture.request("POST", "/api/theme/reset", cookie = fixture.cookie, body = body)
            assertEquals("body=$body", status, response.status)
            val current = fixture.request("GET", "/api/theme", cookie = fixture.cookie)
            assertTrue(current.body.contains("\"version\":1"))
            assertTrue(current.body.contains("\"origin\":\"silverGelatin\""))
        }

        val reset = fixture.request(
            "POST", "/api/theme/reset", cookie = fixture.cookie,
            body = """{"expectedVersion":1}""",
        )
        assertEquals(200, reset.status)
        assertTrue(reset.body.contains("\"version\":2"))
        assertTrue(reset.body.contains("\"origin\":\"obsidian\""))
        val after = fixture.request("GET", "/api/theme", cookie = fixture.cookie)
        assertTrue(after.body.contains("\"version\":2"))
        assertTrue(after.body.contains("\"origin\":\"obsidian\""))
    }

    @Test
    fun putRejectsLowContrastAndInvalidJsonWithoutPersisting() = withThemeServer { fixture ->
        fixture.login()
        val broken = setPath(
            defaults.baseline.toJson(),
            listOf("palette", "text", "muted"),
            JsonValue.Str("#000000"),
        )
        val lowContrast = fixture.request(
            "PUT", "/api/theme", cookie = fixture.cookie,
            body = """{"expectedVersion":0,"spec":${StardustJson.stringify(broken)}}""",
        )
        assertEquals(422, lowContrast.status)
        assertTrue(lowContrast.body.contains("CONTRAST_BELOW_AA"))
        assertTrue(lowContrast.body.contains("\"autoTune\""))

        val malformed = fixture.request(
            "PUT", "/api/theme", cookie = fixture.cookie,
            body = """{"expectedVersion":0,"spec":{""",
        )
        assertEquals(422, malformed.status)
        assertTrue(malformed.body.contains("SCHEMA_INVALID"))

        val current = fixture.request("GET", "/api/theme", cookie = fixture.cookie)
        assertTrue(current.body.contains("\"version\":0"))
    }

    @Test
    fun staticAssetsAndSseUseTheExistingSecurityPipeline() = withThemeServer { fixture ->
        val css = fixture.request("GET", "/darkroom.css")
        assertEquals(200, css.status)
        assertEquals("body{color:#fff}", css.body)
        assertTrue(css.headers.getValue("content-security-policy").contains("script-src 'self'"))

        fixture.login()
        Socket("127.0.0.1", fixture.port).use { socket ->
            socket.soTimeout = 3_000
            writeRequest(
                socket, "GET", "/api/events",
                headers = "Cookie: ${fixture.cookie}\r\nAccept: text/event-stream\r\nConnection: keep-alive\r\n",
            )
            val initial = readSseUntil(socket, "event: connected")
            assertTrue(initial.contains("event: connected"))
            fixture.broadcastThemeUpdate(version = 1)
            val update = readSseUntil(socket, "\"version\":1")
            assertTrue(update.contains("event: theme.updated"))
            assertTrue(update.contains("\"version\":1"))
        }
    }

    private fun setPath(value: JsonValue, path: List<String>, replacement: JsonValue): JsonValue {
        if (path.isEmpty()) return replacement
        val obj = value as JsonValue.Obj
        val head = path.first()
        return JsonValue.Obj(obj.fields + (head to setPath(obj.fields.getValue(head), path.drop(1), replacement)))
    }

    private fun withThemeServer(block: (Fixture) -> Unit) {
        val directory = Files.createTempDirectory("stardust-theme-routes").toFile()
        val fixture = Fixture(directory)
        try {
            fixture.start()
            block(fixture)
        } finally {
            fixture.close()
            directory.deleteRecursively()
        }
    }

    private class Fixture(private val directory: File) {
        private val defaults = ThemeDefaults.load(File("src/main/assets/theme/theme-spec.schema.json").readText())
        private val auth = LanAuthManager(nowMillis = { 1_000L })
        private val repository = ThemeRepository(
            defaults = defaults,
            store = ThemeFileStore(File(directory, "theme"), defaults),
        )
        private var running: RunningLanServer? = null
        var cookie = ""
            private set
        val port: Int get() = running?.port ?: error("server not started")

        fun start() {
            val basePort = ServerSocket(0).use { it.localPort }
            val bound = LanHttpServer.start(
                bindAddress = "127.0.0.1",
                ports = basePort..(basePort + 8).coerceAtMost(65_535),
                authManager = auth,
                mutationService = LanStarMutationService(store = UnusedLanStarStore(), nowMillis = { 1_000L }),
                staticAssetProvider = { name ->
                    if (name == "darkroom.css") {
                        LanWebAsset(ContentType.Text.CSS, "body{color:#fff}".toByteArray())
                    } else {
                        null
                    }
                },
                themeRepository = repository,
            ) as PortBindResult.Bound
            running = bound.value
        }

        fun login() {
            val response = request("POST", "/api/auth/login", body = """{"pin":"${auth.currentPin}"}""")
            assertEquals(200, response.status)
            cookie = response.headers.getValue("set-cookie").substringBefore(';')
        }

        fun broadcastThemeUpdate(version: Int) {
            auth.sseHub.broadcast("theme.updated", "{\"version\":$version}", auth.pinGeneration)
        }

        fun request(method: String, path: String, cookie: String? = null, body: String = ""): HttpResponse {
            Socket("127.0.0.1", port).use { socket ->
                socket.soTimeout = 4_000
                val headers = buildString {
                    cookie?.let { append("Cookie: ").append(it).append("\r\n") }
                    append("Connection: close\r\n")
                }
                writeRequest(socket, method, path, headers, body.toByteArray())
                return readResponse(socket)
            }
        }

        fun close() {
            running?.stop(gracePeriodMillis = 50L, timeoutMillis = 500L)
        }
    }

    private data class HttpResponse(var status: Int = 0, val headers: MutableMap<String, String> = mutableMapOf(), var body: String = "")

    private companion object {
        fun writeRequest(socket: Socket, method: String, path: String, headers: String = "", body: ByteArray = ByteArray(0)) {
            val head = buildString {
                append(method).append(' ').append(path).append(" HTTP/1.1\r\n")
                append("Host: 127.0.0.1:").append(socket.port).append("\r\n")
                append("Origin: http://127.0.0.1:").append(socket.port).append("\r\n")
                if (body.isNotEmpty()) {
                    append("Content-Type: application/json\r\n")
                    append("Content-Length: ").append(body.size).append("\r\n")
                }
                append(headers).append("\r\n")
            }
            socket.getOutputStream().apply {
                write(head.toByteArray())
                if (body.isNotEmpty()) write(body)
                flush()
            }
        }

        fun readResponse(socket: Socket): HttpResponse {
            val input = socket.getInputStream()
            val response = HttpResponse(status = readLine(input).split(' ').getOrNull(1)?.toIntOrNull() ?: error("bad status"))
            while (true) {
                val line = readLine(input)
                if (line.isEmpty()) break
                val separator = line.indexOf(':')
                if (separator > 0) response.headers[line.substring(0, separator).trim().lowercase()] = line.substring(separator + 1).trim()
            }
            val length = response.headers["content-length"]?.toIntOrNull()
            val chunked = response.headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true
            val bytes = when {
                length != null -> {
                    val out = ByteArray(length)
                    var offset = 0
                    while (offset < length) {
                        val read = input.read(out, offset, length - offset)
                        if (read < 0) break
                        offset += read
                    }
                    out.copyOf(offset)
                }
                chunked -> readChunked(input)
                else -> input.readBytes()
            }
            response.body = bytes.toString(Charsets.UTF_8)
            return response
        }

        fun readChunked(input: InputStream): ByteArray {
            val out = ByteArrayOutputStream()
            while (true) {
                val size = readLine(input).substringBefore(';').trim().toInt(16)
                if (size == 0) break
                val chunk = ByteArray(size)
                var offset = 0
                while (offset < size) {
                    val read = input.read(chunk, offset, size - offset)
                    require(read >= 0) { "unexpected EOF in chunk" }
                    offset += read
                }
                out.write(chunk)
                readLine(input)
            }
            return out.toByteArray()
        }

        fun readSseUntil(socket: Socket, marker: String): String {
            val input = socket.getInputStream()
            val buffer = StringBuilder()
            while (!buffer.contains(marker)) {
                val byte = input.read()
                if (byte < 0) break
                buffer.append(byte.toChar())
            }
            return buffer.toString()
        }

        fun readLine(input: InputStream): String {
            val out = ByteArrayOutputStream()
            while (true) {
                val byte = input.read()
                require(byte >= 0) { "unexpected EOF" }
                if (byte == '\n'.code) break
                if (byte != '\r'.code) out.write(byte)
            }
            return out.toString(Charsets.UTF_8.name())
        }
    }

    private class UnusedLanStarStore : LanStarStore {
        override suspend fun getAllStars() = emptyList<com.stardust.app.data.local.entity.StarEntity>()
        override suspend fun getStarById(id: String) = null
        override suspend fun getAllCategories() = emptyList<com.stardust.app.data.local.entity.CategoryEntity>()
        override suspend fun createStar(req: LanCreateStarRequest, id: String, now: Long): LanMutationResult<com.stardust.app.data.local.entity.StarEntity> = error("not used")
        override suspend fun updateStar(id: String, req: LanUpdateStarRequest, now: Long): LanMutationResult<com.stardust.app.data.local.entity.StarEntity> = error("not used")
        override suspend fun moveStar(id: String, req: LanMoveStarRequest, now: Long): LanMutationResult<com.stardust.app.data.local.entity.StarEntity> = error("not used")
        override suspend fun reigniteStar(id: String, req: LanReigniteRequest, now: Long): LanMutationResult<com.stardust.app.data.local.entity.StarEntity> = error("not used")
        override suspend fun deleteStar(id: String, req: LanDeleteStarRequest, now: Long): LanMutationResult<LanDeleteOutcome> = error("not used")
    }
}
