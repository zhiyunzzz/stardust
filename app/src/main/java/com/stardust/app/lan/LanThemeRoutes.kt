package com.stardust.app.lan

import com.stardust.app.core.export.JsonParseException
import com.stardust.app.core.export.JsonValue
import com.stardust.app.core.export.StardustJson
import com.stardust.app.core.theme.ThemeDefaults
import com.stardust.app.core.theme.ThemeRepository
import com.stardust.app.core.theme.ThemeState
import com.stardust.app.core.theme.ThemeViolation
import com.stardust.app.core.theme.ThemeWriteResult
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.header
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put

private const val THEME_JSON_MEDIA_TYPE = "application/json"

/**
 * ThemeSpec endpoints on the S7 server. Every route requires an existing LAN
 * session and inherits the Host/Origin/Referer gate from [LanHttpServer].
 */
internal fun Route.lanThemeRoutes(
    authManager: LanAuthManager,
    themeRepository: ThemeRepository,
) {
    get("/api/theme") {
        if (call.requireSession(authManager) == null) return@get
        call.respondJson(HttpStatusCode.OK, encodeThemeState(themeRepository.current(), themeRepository.defaults))
    }

    put("/api/theme") {
        if (call.requireSession(authManager) == null) return@put
        if (!call.hasJsonContentType()) {
            call.respondJson(
                HttpStatusCode.UnsupportedMediaType,
                LanJsonCodec.encodeError("UNSUPPORTED_MEDIA_TYPE", "Content-Type 必须为 application/json"),
            )
            return@put
        }
        val body = call.readBoundedBody() ?: return@put
        val request = parseThemePut(body)
        if (request is ThemePutParse.Error) {
            call.respondInvalid(listOf(request.violation))
            return@put
        }
        val parsed = (request as ThemePutParse.Ok).value
        when (val result = themeRepository.save(parsed.expectedVersion, parsed.spec)) {
            is ThemeWriteResult.Success -> call.respondJson(
                HttpStatusCode.OK,
                StardustJson.stringify(encodeCurrent(result.state)),
            )
            is ThemeWriteResult.Conflict -> call.respondThemeConflict(result.current)
            is ThemeWriteResult.Invalid -> call.respondInvalid(result.violations)
            is ThemeWriteResult.Failure -> call.respondJson(
                HttpStatusCode.InternalServerError,
                LanJsonCodec.encodeError("THEME_WRITE_FAILED", result.message),
            )
        }
    }

    post("/api/theme/reset") {
        if (call.requireSession(authManager) == null) return@post
        if (!call.hasJsonContentType()) {
            call.respondJson(
                HttpStatusCode.UnsupportedMediaType,
                LanJsonCodec.encodeError("UNSUPPORTED_MEDIA_TYPE", "Content-Type 必须为 application/json"),
            )
            return@post
        }
        val body = call.readBoundedBody() ?: return@post
        val request = parseThemeReset(body)
        if (request is ThemeResetParse.Error) {
            call.respondInvalid(listOf(request.violation))
            return@post
        }
        val parsed = (request as ThemeResetParse.Ok).value
        when (val result = themeRepository.reset(parsed.expectedVersion)) {
            is ThemeWriteResult.Success -> call.respondJson(
                HttpStatusCode.OK,
                StardustJson.stringify(encodeCurrent(result.state)),
            )
            is ThemeWriteResult.Conflict -> call.respondThemeConflict(result.current)
            is ThemeWriteResult.Invalid -> call.respondInvalid(result.violations)
            is ThemeWriteResult.Failure -> call.respondJson(
                HttpStatusCode.InternalServerError,
                LanJsonCodec.encodeError("THEME_WRITE_FAILED", result.message),
            )
        }
    }
}

private data class ThemePutRequest(val expectedVersion: Long, val spec: JsonValue.Obj)
private data class ThemeResetRequest(val expectedVersion: Long)

private sealed interface ThemePutParse {
    data class Ok(val value: ThemePutRequest) : ThemePutParse
    data class Error(val violation: ThemeViolation) : ThemePutParse
}

private sealed interface ThemeResetParse {
    data class Ok(val value: ThemeResetRequest) : ThemeResetParse
    data class Error(val violation: ThemeViolation) : ThemeResetParse
}

private fun parseJsonObject(body: String): JsonValue.Obj? = try {
    StardustJson.parse(body) as? JsonValue.Obj
} catch (_: JsonParseException) {
    null
}

private fun parseExpectedVersion(root: JsonValue.Obj): Long? {
    val versionNumber = (root.fields["expectedVersion"] as? JsonValue.Num)?.value ?: return null
    if (!versionNumber.isFinite() || versionNumber < 0 || versionNumber % 1.0 != 0.0 ||
        versionNumber > 9_007_199_254_740_991.0
    ) return null
    return versionNumber.toLong()
}

private fun parseThemeReset(body: String): ThemeResetParse {
    val root = parseJsonObject(body)
        ?: return ThemeResetParse.Error(invalid("$", "请求体必须是 JSON 对象"))
    if (root.fields.keys != setOf("expectedVersion")) {
        return ThemeResetParse.Error(invalid("$", "请求体字段必须恰为 expectedVersion"))
    }
    val version = parseExpectedVersion(root)
        ?: return ThemeResetParse.Error(invalid("$.expectedVersion", "expectedVersion 必须是非负整数"))
    return ThemeResetParse.Ok(ThemeResetRequest(version))
}

private fun parseThemePut(body: String): ThemePutParse {
    val root = try {
        StardustJson.parse(body) as? JsonValue.Obj
            ?: return ThemePutParse.Error(invalid("$", "请求体必须是 JSON 对象"))
    } catch (e: JsonParseException) {
        return ThemePutParse.Error(invalid("$", "JSON 语法错误：${e.message}"))
    }
    if (root.fields.keys != setOf("expectedVersion", "spec")) {
        return ThemePutParse.Error(invalid("$", "请求体字段必须恰为 expectedVersion 与 spec"))
    }
    val expectedVersion = parseExpectedVersion(root)
    if (expectedVersion == null) {
        return ThemePutParse.Error(invalid("$.expectedVersion", "expectedVersion 必须是非负整数"))
    }
    val spec = root.fields["spec"] as? JsonValue.Obj
        ?: return ThemePutParse.Error(invalid("$.spec", "spec 必须是 ThemeSpec 对象"))
    return ThemePutParse.Ok(ThemePutRequest(expectedVersion, spec))
}

private fun invalid(path: String, message: String): ThemeViolation =
    ThemeViolation(path = path, code = "SCHEMA_INVALID", message = message)

private fun ApplicationCall.hasJsonContentType(): Boolean {
    val raw = request.header(HttpHeaders.ContentType) ?: return false
    return raw.substringBefore(';').trim().equals(THEME_JSON_MEDIA_TYPE, ignoreCase = true)
}

private suspend fun ApplicationCall.respondInvalid(violations: List<ThemeViolation>) {
    respondJson(
        HttpStatusCode.UnprocessableEntity,
        StardustJson.stringify(
            JsonValue.Obj(
                linkedMapOf(
                    "error" to JsonValue.Str("THEME_INVALID"),
                    "violations" to JsonValue.Arr(violations.map { it.toJson() }),
                ),
            ),
        ),
    )
}

private suspend fun ApplicationCall.respondThemeConflict(current: ThemeState) {
    respondJson(
        HttpStatusCode.Conflict,
        StardustJson.stringify(
            JsonValue.Obj(
                linkedMapOf(
                    "error" to JsonValue.Str("VERSION_CONFLICT"),
                    "message" to JsonValue.Str("主题版本已变化，请先载入最新版本"),
                    "version" to JsonValue.Num(current.version.toDouble()),
                    "spec" to current.spec.toJson(),
                ),
            ),
        ),
    )
}

private fun encodeCurrent(state: ThemeState): JsonValue.Obj = JsonValue.Obj(
    linkedMapOf(
        "version" to JsonValue.Num(state.version.toDouble()),
        "spec" to state.spec.toJson(),
    ),
)

internal fun encodeThemeState(state: ThemeState, defaults: ThemeDefaults): String = StardustJson.stringify(
    JsonValue.Obj(
        linkedMapOf(
            "version" to JsonValue.Num(state.version.toDouble()),
            "spec" to state.spec.toJson(),
            "baseline" to defaults.baseline.toJson(),
            "presets" to JsonValue.Arr(
                defaults.presets.map { preset ->
                    JsonValue.Obj(
                        linkedMapOf(
                            "id" to JsonValue.Str(preset.id),
                            "label" to JsonValue.Str(preset.label),
                            "summary" to JsonValue.Str(preset.summary),
                            "order" to JsonValue.Num(preset.order.toDouble()),
                            "baseline" to JsonValue.Bool(preset.baseline),
                            "spec" to preset.spec.toJson(),
                        ),
                    )
                },
            ),
        ),
    ),
)
