package com.stardust.app.lan

import com.stardust.app.core.export.JsonValue
import com.stardust.app.core.export.StardustJson
import com.stardust.app.core.theme.ThemeRepository
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.contentLength
import io.ktor.server.request.header
import io.ktor.server.request.httpMethod
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.sse.SSE
import io.ktor.server.sse.sse
import io.ktor.sse.ServerSentEvent
import io.ktor.utils.io.readBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.readByteArray
import java.io.IOException

private const val MAX_REQUEST_BODY_BYTES = 128 * 1024
private const val BODY_READ_TIMEOUT_MILLIS = 5_000L
private const val SSE_HEARTBEAT_INTERVAL_MILLIS = 15_000L
private const val SSE_BUFFER_CAPACITY = 32
private const val STATIC_CSP =
    "default-src 'self'; script-src 'self'; style-src 'self'; connect-src 'self'; " +
        "img-src 'self' data:; frame-ancestors 'none'; base-uri 'none'; form-action 'self'"

data class LanWebAsset(
    val contentType: ContentType,
    val bytes: ByteArray,
)

fun interface LanStaticAssetProvider {
    fun load(assetName: String): LanWebAsset?
}

private val ALLOWED_STATIC_ASSETS = mapOf(
    "/" to "index.html",
    "/index.html" to "index.html",
    "/style.css" to "style.css",
    "/app.js" to "app.js",
    "/theme-core.js" to "theme-core.js",
    "/darkroom.js" to "darkroom.js",
    "/darkroom.css" to "darkroom.css",
    "/theme-spec.schema.json" to "theme-spec.schema.json",
)

class RunningLanServer(
    val host: String,
    val port: Int,
    val originValidator: LanOriginValidator,
    private val engine: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>,
    private val authManager: LanAuthManager,
) {
    val baseUrl: String = originValidator.allowedOrigin

    fun stop(gracePeriodMillis: Long = 300L, timeoutMillis: Long = 1_500L) {
        authManager.revokeAllSessions()
        runCatching { engine.stop(gracePeriodMillis, timeoutMillis) }
    }
}

/**
 * Starts an embedded Ktor CIO HTTP + SSE server bound strictly to [bindAddress]
 * on the first free port in [ports].
 */
object LanHttpServer {
    fun start(
        bindAddress: String,
        ports: IntRange = LAN_PORT_MIN..LAN_PORT_MAX,
        authManager: LanAuthManager,
        mutationService: LanStarMutationService,
        staticAssetProvider: LanStaticAssetProvider? = null,
        nowMillis: () -> Long = System::currentTimeMillis,
        themeRepository: ThemeRepository? = null,
    ): PortBindResult<RunningLanServer> {
        return LanPortBinder.bindFirstAvailablePort(ports = ports) { port ->
            val originValidator = LanOriginValidator(allowedHost = bindAddress, allowedPort = port)
            val engine = embeddedServer(
                factory = CIO,
                configure = {
                    connector {
                        host = bindAddress
                        this.port = port
                    }
                },
            ) {
                install(SSE)
                install(StatusPages) {
                    exception<Throwable> { call, _ ->
                        call.respondJson(
                            HttpStatusCode.InternalServerError,
                            LanJsonCodec.encodeError("INTERNAL_ERROR", "服务端处理失败"),
                        )
                    }
                }

                // Mandatory Host + Origin/Referer gate runs before routing on every request.
                intercept(ApplicationCallPipeline.Plugins) {
                    call.applySecurityHeaders()
                    val hostValues = call.request.headers.getAll(HttpHeaders.Host)
                    if (hostValues == null || hostValues.size != 1 || !originValidator.validateHost(hostValues[0])) {
                        call.respondJson(
                            HttpStatusCode.Forbidden,
                            LanJsonCodec.encodeError("INVALID_HOST", "非法 Host 请求头"),
                        )
                        finish()
                        return@intercept
                    }
                    val originValues = call.request.headers.getAll(HttpHeaders.Origin)
                    val refererValues = call.request.headers.getAll(HttpHeaders.Referrer)
                    if ((originValues != null && originValues.size != 1) ||
                        (refererValues != null && refererValues.size != 1)
                    ) {
                        call.respondJson(
                            HttpStatusCode.Forbidden,
                            LanJsonCodec.encodeError("INVALID_ORIGIN", "重复的 Origin 或 Referer 请求头"),
                        )
                        finish()
                        return@intercept
                    }
                    val method = call.request.httpMethod
                    val isStateChanging = method != HttpMethod.Get && method != HttpMethod.Head
                    if (!originValidator.validateOrigin(originValues?.firstOrNull(), refererValues?.firstOrNull(), isStateChanging)) {
                        call.respondJson(
                            HttpStatusCode.Forbidden,
                            LanJsonCodec.encodeError("INVALID_ORIGIN", "非法 Origin 或 Referer 请求头"),
                        )
                        finish()
                        return@intercept
                    }
                }

                routing {
                    for ((routePath, assetName) in ALLOWED_STATIC_ASSETS) {
                        get(routePath) {
                            val asset = staticAssetProvider?.load(assetName)
                            if (asset == null) {
                                call.respondJson(
                                    HttpStatusCode.NotFound,
                                    LanJsonCodec.encodeError("WEB_ASSET_NOT_FOUND", "静态工作台资源缺失：$assetName"),
                                )
                                return@get
                            }
                            call.response.header("Content-Security-Policy", STATIC_CSP)
                            call.respondBytes(
                                bytes = asset.bytes,
                                contentType = asset.contentType,
                                status = HttpStatusCode.OK,
                            )
                        }
                    }

                    get("/api/health") {
                        call.respondJson(
                            HttpStatusCode.OK,
                            StardustJson.stringify(
                                JsonValue.Obj(
                                    linkedMapOf(
                                        "ok" to JsonValue.Bool(true),
                                        "apiVersion" to JsonValue.Num(1.0),
                                    ),
                                ),
                            ),
                        )
                    }

                    if (themeRepository != null) {
                        lanThemeRoutes(authManager, themeRepository)
                    }

                    post("/api/auth/login") {
                        val body = call.readBoundedBody() ?: return@post
                        val request = when (val decoded = LanJsonCodec.decodePinLogin(body)) {
                            is DecodeResult.Ok -> decoded.value
                            is DecodeResult.Error -> {
                                call.respondJson(
                                    HttpStatusCode.BadRequest,
                                    LanJsonCodec.encodeError(decoded.code, decoded.message),
                                )
                                return@post
                            }
                        }
                        when (val result = authManager.exchangePin(request.pin)) {
                            is LanAuthResult.Success -> {
                                val ttlSec = ((result.session.expiresAtMillis - nowMillis()) / 1000L).coerceAtLeast(1L)
                                call.response.header(
                                    HttpHeaders.SetCookie,
                                    "$LAN_SESSION_COOKIE_NAME=${result.session.token}; Path=/; HttpOnly; SameSite=Strict; Max-Age=$ttlSec",
                                )
                                call.respondJson(
                                    HttpStatusCode.OK,
                                    StardustJson.stringify(
                                        JsonValue.Obj(
                                            linkedMapOf(
                                                "authenticated" to JsonValue.Bool(true),
                                                "pinGeneration" to JsonValue.Num(result.session.pinGeneration.toDouble()),
                                                "expiresAt" to JsonValue.Num(result.session.expiresAtMillis.toDouble()),
                                            ),
                                        ),
                                    ),
                                )
                            }
                            LanAuthResult.InvalidPin -> call.respondJson(
                                HttpStatusCode.Unauthorized,
                                LanJsonCodec.encodeError("INVALID_PIN", "PIN 不正确"),
                            )
                            LanAuthResult.PinAlreadyConsumed -> call.respondJson(
                                HttpStatusCode.Unauthorized,
                                LanJsonCodec.encodeError("PIN_CONSUMED", "当前一次性 PIN 已被使用，请在手机端重置"),
                            )
                            is LanAuthResult.RateLimited -> {
                                val retrySec = ((result.retryAfterMillis + 999L) / 1000L).coerceAtLeast(1L)
                                call.response.header(HttpHeaders.RetryAfter, retrySec.toString())
                                call.respondJson(
                                    HttpStatusCode.TooManyRequests,
                                    LanJsonCodec.encodeError("RATE_LIMITED", "PIN 尝试次数过多，请稍后重试"),
                                )
                            }
                        }
                    }

                    post("/api/auth/logout") {
                        val token = call.extractSessionToken()
                        authManager.revokeSession(token)
                        call.response.header(
                            HttpHeaders.SetCookie,
                            "$LAN_SESSION_COOKIE_NAME=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0",
                        )
                        call.respondJson(
                            HttpStatusCode.OK,
                            StardustJson.stringify(
                                JsonValue.Obj(linkedMapOf("ok" to JsonValue.Bool(true))),
                            ),
                        )
                    }

                    get("/api/auth/me") {
                        val session = call.requireSession(authManager) ?: return@get
                        call.respondJson(
                            HttpStatusCode.OK,
                            StardustJson.stringify(
                                JsonValue.Obj(
                                    linkedMapOf(
                                        "authenticated" to JsonValue.Bool(true),
                                        "pinGeneration" to JsonValue.Num(session.pinGeneration.toDouble()),
                                        "expiresAt" to JsonValue.Num(session.expiresAtMillis.toDouble()),
                                    ),
                                ),
                            ),
                        )
                    }

                    get("/api/snapshot") {
                        if (call.requireSession(authManager) == null) return@get
                        val stars = mutationService.listStars()
                        val categories = mutationService.listCategories()
                        call.respondJson(
                            HttpStatusCode.OK,
                            LanJsonCodec.encodeSnapshot(stars, categories, nowMillis()),
                        )
                    }

                    get("/api/stars") {
                        if (call.requireSession(authManager) == null) return@get
                        val stars = mutationService.listStars()
                        call.respondJson(
                            HttpStatusCode.OK,
                            StardustJson.stringify(
                                JsonValue.Obj(
                                    linkedMapOf("stars" to JsonValue.Arr(stars.map(LanJsonCodec::encodeStar))),
                                ),
                            ),
                        )
                    }

                    get("/api/stars/{id}") {
                        if (call.requireSession(authManager) == null) return@get
                        val id = call.parameters["id"]?.takeIf { it.isNotBlank() }
                        if (id == null) {
                            call.respondJson(
                                HttpStatusCode.BadRequest,
                                LanJsonCodec.encodeError("INVALID_ID", "星体 ID 无效"),
                            )
                            return@get
                        }
                        val star = mutationService.getStar(id)
                        if (star == null) {
                            call.respondJson(
                                HttpStatusCode.NotFound,
                                LanJsonCodec.encodeError("NOT_FOUND", "星体不存在：$id"),
                            )
                            return@get
                        }
                        call.respondJson(HttpStatusCode.OK, StardustJson.stringify(LanJsonCodec.encodeStar(star)))
                    }

                    get("/api/categories") {
                        if (call.requireSession(authManager) == null) return@get
                        val categories = mutationService.listCategories()
                        call.respondJson(
                            HttpStatusCode.OK,
                            StardustJson.stringify(
                                JsonValue.Obj(
                                    linkedMapOf(
                                        "categories" to JsonValue.Arr(categories.map(LanJsonCodec::encodeCategory)),
                                    ),
                                ),
                            ),
                        )
                    }

                    post("/api/stars") {
                        if (call.requireSession(authManager) == null) return@post
                        val body = call.readBoundedBody() ?: return@post
                        val request = when (val decoded = LanJsonCodec.decodeCreateStar(body)) {
                            is DecodeResult.Ok -> decoded.value
                            is DecodeResult.Error -> {
                                call.respondJson(
                                    HttpStatusCode.BadRequest,
                                    LanJsonCodec.encodeError(decoded.code, decoded.message),
                                )
                                return@post
                            }
                        }
                        when (val result = mutationService.createStar(request)) {
                            is LanMutationResult.Success -> {
                                val payload = StardustJson.stringify(LanJsonCodec.encodeStar(result.value))
                                authManager.sseHub.broadcast("star.changed", payload, authManager.pinGeneration)
                                call.respondJson(HttpStatusCode.Created, payload)
                            }
                            else -> call.respondMutationFailure(result)
                        }
                    }

                    patch("/api/stars/{id}") {
                        if (call.requireSession(authManager) == null) return@patch
                        val id = call.parameters["id"]?.takeIf { it.isNotBlank() }
                            ?: return@patch call.respondJson(
                                HttpStatusCode.BadRequest,
                                LanJsonCodec.encodeError("INVALID_ID", "星体 ID 无效"),
                            )
                        val body = call.readBoundedBody() ?: return@patch
                        val request = when (val decoded = LanJsonCodec.decodeUpdateStar(body)) {
                            is DecodeResult.Ok -> decoded.value
                            is DecodeResult.Error -> {
                                call.respondJson(
                                    HttpStatusCode.BadRequest,
                                    LanJsonCodec.encodeError(decoded.code, decoded.message),
                                )
                                return@patch
                            }
                        }
                        when (val result = mutationService.updateStar(id, request)) {
                            is LanMutationResult.Success -> {
                                val payload = StardustJson.stringify(LanJsonCodec.encodeStar(result.value))
                                authManager.sseHub.broadcast("star.changed", payload, authManager.pinGeneration)
                                call.respondJson(HttpStatusCode.OK, payload)
                            }
                            else -> call.respondMutationFailure(result)
                        }
                    }

                    post("/api/stars/{id}/move") {
                        if (call.requireSession(authManager) == null) return@post
                        val id = call.parameters["id"]?.takeIf { it.isNotBlank() }
                            ?: return@post call.respondJson(
                                HttpStatusCode.BadRequest,
                                LanJsonCodec.encodeError("INVALID_ID", "星体 ID 无效"),
                            )
                        val body = call.readBoundedBody() ?: return@post
                        val request = when (val decoded = LanJsonCodec.decodeMoveStar(body)) {
                            is DecodeResult.Ok -> decoded.value
                            is DecodeResult.Error -> {
                                call.respondJson(
                                    HttpStatusCode.BadRequest,
                                    LanJsonCodec.encodeError(decoded.code, decoded.message),
                                )
                                return@post
                            }
                        }
                        when (val result = mutationService.moveStar(id, request)) {
                            is LanMutationResult.Success -> {
                                val payload = StardustJson.stringify(LanJsonCodec.encodeStar(result.value))
                                authManager.sseHub.broadcast("star.changed", payload, authManager.pinGeneration)
                                call.respondJson(HttpStatusCode.OK, payload)
                            }
                            else -> call.respondMutationFailure(result)
                        }
                    }

                    post("/api/stars/{id}/reignite") {
                        if (call.requireSession(authManager) == null) return@post
                        val id = call.parameters["id"]?.takeIf { it.isNotBlank() }
                            ?: return@post call.respondJson(
                                HttpStatusCode.BadRequest,
                                LanJsonCodec.encodeError("INVALID_ID", "星体 ID 无效"),
                            )
                        val body = call.readBoundedBody() ?: return@post
                        val request = when (val decoded = LanJsonCodec.decodeReignite(body)) {
                            is DecodeResult.Ok -> decoded.value
                            is DecodeResult.Error -> {
                                call.respondJson(
                                    HttpStatusCode.BadRequest,
                                    LanJsonCodec.encodeError(decoded.code, decoded.message),
                                )
                                return@post
                            }
                        }
                        when (val result = mutationService.reigniteStar(id, request)) {
                            is LanMutationResult.Success -> {
                                val payload = StardustJson.stringify(LanJsonCodec.encodeStar(result.value))
                                authManager.sseHub.broadcast("star.changed", payload, authManager.pinGeneration)
                                call.respondJson(HttpStatusCode.OK, payload)
                            }
                            else -> call.respondMutationFailure(result)
                        }
                    }

                    delete("/api/stars/{id}") {
                        if (call.requireSession(authManager) == null) return@delete
                        val id = call.parameters["id"]?.takeIf { it.isNotBlank() }
                            ?: return@delete call.respondJson(
                                HttpStatusCode.BadRequest,
                                LanJsonCodec.encodeError("INVALID_ID", "星体 ID 无效"),
                            )
                        val body = call.readBoundedBody() ?: return@delete
                        val request = when (val decoded = LanJsonCodec.decodeDeleteStar(body)) {
                            is DecodeResult.Ok -> decoded.value
                            is DecodeResult.Error -> {
                                call.respondJson(
                                    HttpStatusCode.BadRequest,
                                    LanJsonCodec.encodeError(decoded.code, decoded.message),
                                )
                                return@delete
                            }
                        }
                        when (val result = mutationService.deleteStar(id, request)) {
                            is LanMutationResult.Success -> {
                                val payload = StardustJson.stringify(
                                    JsonValue.Obj(
                                        linkedMapOf(
                                            "id" to JsonValue.Str(result.value.starId),
                                            "mode" to JsonValue.Str(result.value.mode.name),
                                            "deletedCount" to JsonValue.Num(result.value.deletedCount.toDouble()),
                                        ),
                                    ),
                                )
                                authManager.sseHub.broadcast("star.deleted", payload, authManager.pinGeneration)
                                call.respondJson(HttpStatusCode.OK, payload)
                            }
                            else -> call.respondMutationFailure(result)
                        }
                    }

                    sse("/api/events") {
                        val outgoing = Channel<ServerSentEvent>(capacity = SSE_BUFFER_CAPACITY)
                        val registered = authManager.registerSseIfValid(
                            token = call.extractSessionToken(),
                            send = { event, data ->
                                outgoing.trySend(ServerSentEvent(data = data, event = event)).isSuccess
                            },
                            close = {
                                outgoing.close()
                            },
                        )
                        if (registered == null) {
                            outgoing.close()
                            close()
                            return@sse
                        }
                        val (session, client) = registered
                        try {
                            if (authManager.validateSession(session.token) == null) {
                                return@sse
                            }
                            send(
                                ServerSentEvent(
                                    event = "connected",
                                    data = StardustJson.stringify(
                                        JsonValue.Obj(
                                            linkedMapOf(
                                                "serverTime" to JsonValue.Num(nowMillis().toDouble()),
                                                "pinGeneration" to JsonValue.Num(session.pinGeneration.toDouble()),
                                            ),
                                        ),
                                    ),
                                ),
                            )
                            while (true) {
                                val event = withTimeoutOrNull(SSE_HEARTBEAT_INTERVAL_MILLIS) {
                                    outgoing.receiveCatching()
                                }
                                if (event == null) {
                                    if (authManager.validateSession(session.token) == null) {
                                        break
                                    }
                                    send(ServerSentEvent(comments = "keepalive"))
                                    continue
                                }
                                val payload = event.getOrNull() ?: break
                                if (authManager.validateSession(session.token) == null) {
                                    break
                                }
                                send(payload)
                            }
                        } catch (_: CancellationException) {
                            // Normal close triggered by client disconnect, PIN reset, or shutdown.
                        } catch (_: IOException) {
                            // Client dropped the socket mid-stream.
                        } finally {
                            outgoing.close()
                            authManager.sseHub.unregister(client.id)
                        }
                    }
                }
            }
            try {
                engine.start(wait = false)
            } catch (error: Throwable) {
                runCatching { engine.stop(0L, 0L) }
                throw error
            }
            RunningLanServer(
                host = bindAddress,
                port = port,
                originValidator = originValidator,
                engine = engine,
                authManager = authManager,
            )
        }
    }
}

private fun ApplicationCall.applySecurityHeaders() {
    response.header("X-Content-Type-Options", "nosniff")
    response.header("X-Frame-Options", "DENY")
    response.header("Referrer-Policy", "no-referrer")
    response.header(HttpHeaders.CacheControl, "no-store")
}

internal suspend fun ApplicationCall.respondJson(status: HttpStatusCode, json: String) {
    respondText(text = json, contentType = ContentType.Application.Json, status = status)
}

private suspend fun ApplicationCall.respondMutationFailure(result: LanMutationResult<*>) {
    when (result) {
        is LanMutationResult.Conflict -> respondJson(
            HttpStatusCode.Conflict,
            LanJsonCodec.encodeConflict(result),
        )
        is LanMutationResult.NotFound -> respondJson(
            HttpStatusCode.NotFound,
            LanJsonCodec.encodeError("NOT_FOUND", result.message),
        )
        is LanMutationResult.BadRequest -> respondJson(
            HttpStatusCode.BadRequest,
            LanJsonCodec.encodeError(result.code, result.message),
        )
        is LanMutationResult.Success -> error("Unexpected success passed to respondMutationFailure")
    }
}

internal suspend fun ApplicationCall.readBoundedBody(): String? {
    val declaredLength = request.contentLength()
    if (declaredLength == null) {
        respondJson(
            HttpStatusCode.LengthRequired,
            LanJsonCodec.encodeError("LENGTH_REQUIRED", "请求体必须提供 Content-Length"),
        )
        return null
    }
    if (declaredLength > MAX_REQUEST_BODY_BYTES) {
        respondJson(
            HttpStatusCode.PayloadTooLarge,
            LanJsonCodec.encodeError("PAYLOAD_TOO_LARGE", "请求体超过上限"),
        )
        return null
    }
    val packet = withTimeoutOrNull(BODY_READ_TIMEOUT_MILLIS) {
        receiveChannel().readBuffer(declaredLength)
    } ?: run {
        respondJson(
            HttpStatusCode.RequestTimeout,
            LanJsonCodec.encodeError("REQUEST_TIMEOUT", "读取请求体超时"),
        )
        return null
    }
    val bytes = packet.readByteArray()
    return bytes.toString(Charsets.UTF_8)
}

internal suspend fun ApplicationCall.requireSession(authManager: LanAuthManager): LanSession? {
    val session = authManager.validateSession(extractSessionToken())
    if (session == null) {
        respondJson(
            HttpStatusCode.Unauthorized,
            LanJsonCodec.encodeError("UNAUTHORIZED", "会话未登录或已失效，请重新输入 PIN"),
        )
    }
    return session
}

private fun ApplicationCall.extractSessionToken(): String? {
    val authHeader = request.header(HttpHeaders.Authorization)?.trim()
    if (authHeader != null && authHeader.startsWith("Bearer ", ignoreCase = true)) {
        val token = authHeader.substring(7).trim()
        if (token.isNotEmpty()) return token
    }
    val cookieHeader = request.header(HttpHeaders.Cookie) ?: return null
    for (part in cookieHeader.split(';')) {
        val eq = part.indexOf('=')
        if (eq <= 0) continue
        val name = part.substring(0, eq).trim()
        if (name == LAN_SESSION_COOKIE_NAME) {
            return part.substring(eq + 1).trim().takeIf { it.isNotEmpty() }
        }
    }
    return null
}
