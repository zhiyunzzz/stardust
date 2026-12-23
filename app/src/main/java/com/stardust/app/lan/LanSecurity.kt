package com.stardust.app.lan

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

const val LAN_SESSION_COOKIE_NAME = "stardust_lan_session"
const val DEFAULT_LAN_SESSION_TTL_MILLIS = 8L * 60L * 60L * 1000L
const val DEFAULT_LAN_MAX_FAILED_ATTEMPTS = 5
const val DEFAULT_LAN_LOCKOUT_MILLIS = 30_000L

/**
 * Validates HTTP `Host`, `Origin`, and `Referer` headers strictly against the
 * bound LAN IP and port to block DNS rebinding and cross-site CSRF requests.
 */
class LanOriginValidator(
    allowedHost: String,
    val allowedPort: Int,
) {
    val allowedHost: String = allowedHost.trim().lowercase()
    val allowedOrigin: String = formatOrigin(this.allowedHost, allowedPort)

    init {
        require(this.allowedHost.isNotEmpty()) { "allowedHost must not be blank" }
        require(allowedPort in 1..65535) { "allowedPort must be in 1..65535" }
    }

    fun validateHost(hostHeader: String?): Boolean {
        val raw = hostHeader?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        if (containsUnsafeHostChars(raw)) return false
        val parsed = parseHostPort(raw) ?: return false
        val port = parsed.port ?: return false
        return parsed.host == allowedHost && port == allowedPort
    }

    fun validateOrigin(
        originHeader: String?,
        refererHeader: String?,
        isStateChanging: Boolean,
    ): Boolean {
        if (originHeader != null) {
            val trimmed = originHeader.trim()
            if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) return false
            return isExactAllowedOrigin(trimmed)
        }
        if (refererHeader != null) {
            val trimmed = refererHeader.trim()
            if (trimmed.isEmpty()) return false
            return isAllowedReferer(trimmed)
        }
        // State-changing requests must carry a matching Origin or Referer.
        return !isStateChanging
    }

    private fun isExactAllowedOrigin(origin: String): Boolean {
        if (origin.any { it.isWhitespace() || it == '\\' }) return false
        val parsed = parseOriginParts(origin) ?: return false
        if (parsed.remainder.isNotEmpty()) return false
        return parsed.scheme == "http" && parsed.host == allowedHost && parsed.port == allowedPort
    }

    private fun isAllowedReferer(referer: String): Boolean {
        if (referer.any { it.isWhitespace() || it == '\\' }) return false
        val parsed = parseOriginParts(referer) ?: return false
        if (parsed.scheme != "http" || parsed.host != allowedHost || parsed.port != allowedPort) {
            return false
        }
        val rem = parsed.remainder
        return rem.isEmpty() || rem.startsWith('/') || rem.startsWith('?') || rem.startsWith('#')
    }

    private data class ParsedHostPort(val host: String, val port: Int?)
    private data class ParsedOrigin(val scheme: String, val host: String, val port: Int?, val remainder: String)

    private fun parseOriginParts(value: String): ParsedOrigin? {
        val schemeSep = value.indexOf("://")
        if (schemeSep <= 0) return null
        val scheme = value.substring(0, schemeSep).lowercase()
        val afterScheme = value.substring(schemeSep + 3)
        val authorityEnd = afterScheme.indexOfFirst { it == '/' || it == '?' || it == '#' }
        val authority = if (authorityEnd >= 0) afterScheme.substring(0, authorityEnd) else afterScheme
        val remainder = if (authorityEnd >= 0) afterScheme.substring(authorityEnd) else ""
        if (authority.isEmpty() || containsUnsafeHostChars(authority)) return null
        val hostPort = parseHostPort(authority) ?: return null
        return ParsedOrigin(scheme, hostPort.host, hostPort.port, remainder)
    }

    private fun parseHostPort(authority: String): ParsedHostPort? {
        return if (authority.startsWith('[')) {
            val closeIdx = authority.indexOf(']')
            if (closeIdx <= 1) return null
            val host = authority.substring(1, closeIdx).lowercase()
            if (host.contains('%')) return null
            val rest = authority.substring(closeIdx + 1)
            if (rest.isEmpty()) return ParsedHostPort(host, null)
            if (!rest.startsWith(':')) return null
            val port = parseStrictPort(rest.substring(1)) ?: return null
            ParsedHostPort(host, port)
        } else {
            val colonIdx = authority.indexOf(':')
            if (colonIdx < 0) return ParsedHostPort(authority.lowercase(), null)
            if (authority.indexOf(':', colonIdx + 1) >= 0) return null
            val host = authority.substring(0, colonIdx).lowercase()
            if (host.isEmpty()) return null
            val port = parseStrictPort(authority.substring(colonIdx + 1)) ?: return null
            ParsedHostPort(host, port)
        }
    }

    private fun parseStrictPort(raw: String): Int? {
        if (raw.isEmpty() || raw.length > 5 || raw.any { it !in '0'..'9' }) return null
        if (raw.length > 1 && raw[0] == '0') return null
        return raw.toIntOrNull()?.takeIf { it in 1..65535 }
    }

    private fun containsUnsafeHostChars(value: String): Boolean {
        return value.any {
            it.isWhitespace() || it == '@' || it == '/' || it == '\\' || it == '?' || it == '#'
        }
    }

    companion object {
        fun formatOrigin(host: String, port: Int): String {
            val normalized = host.trim().lowercase()
            val formattedHost = if (normalized.contains(':') && !normalized.startsWith('[')) {
                "[$normalized]"
            } else {
                normalized
            }
            return "http://$formattedHost:$port"
        }
    }
}

data class LanSession(
    val token: String,
    val pinGeneration: Long,
    val createdAtMillis: Long,
    val expiresAtMillis: Long,
)

sealed interface LanAuthResult {
    data class Success(val session: LanSession) : LanAuthResult
    data object InvalidPin : LanAuthResult
    data object PinAlreadyConsumed : LanAuthResult
    data class RateLimited(val retryAfterMillis: Long) : LanAuthResult
}

data class SseClientHandle(
    val id: String,
    val sessionToken: String,
    val pinGeneration: Long,
    val send: (event: String, data: String) -> Boolean,
    val close: () -> Unit,
)

/**
 * Tracks live SSE connections so PIN resets, logouts, and server shutdowns
 * immediately sever every affected stream without waiting for a heartbeat.
 */
class LanSseHub {
    private val clients = ConcurrentHashMap<String, SseClientHandle>()
    private val idCounter = AtomicLong(0L)

    val activeCount: Int
        get() = clients.size

    fun register(
        sessionToken: String,
        pinGeneration: Long,
        send: (event: String, data: String) -> Boolean,
        close: () -> Unit,
    ): SseClientHandle {
        val id = "sse-${idCounter.incrementAndGet()}"
        val handle = SseClientHandle(id, sessionToken, pinGeneration, send, close)
        clients[id] = handle
        return handle
    }

    fun unregister(id: String) {
        clients.remove(id)
    }

    fun disconnectAll(): Int {
        val snapshot = ArrayList(clients.values)
        clients.clear()
        for (client in snapshot) {
            runCatching { client.close() }
        }
        return snapshot.size
    }

    fun disconnectBySession(sessionToken: String): Int {
        val matched = ArrayList<SseClientHandle>()
        val iterator = clients.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.value.sessionToken == sessionToken) {
                if (clients.remove(entry.key, entry.value)) {
                    matched.add(entry.value)
                }
            }
        }
        for (client in matched) {
            runCatching { client.close() }
        }
        return matched.size
    }

    fun broadcast(event: String, data: String, expectedPinGeneration: Long? = null) {
        val snapshot = ArrayList(clients.values)
        for (client in snapshot) {
            if (expectedPinGeneration != null && client.pinGeneration != expectedPinGeneration) {
                if (clients.remove(client.id, client)) {
                    runCatching { client.close() }
                }
                continue
            }
            val delivered = runCatching { client.send(event, data) }.getOrDefault(false)
            if (!delivered && clients.remove(client.id, client)) {
                runCatching { client.close() }
            }
        }
    }
}

/**
 * In-memory PIN + session token manager.
 *
 * - PINs are 6 digits generated with [SecureRandom] and never persisted.
 * - With [oneTimePin] enabled (default), each PIN can exchange for one session;
 *   existing sessions stay alive via `HttpOnly; SameSite=Strict` cookie until
 *   expiry, logout, or [resetPin].
 * - [resetPin] atomically rotates the PIN, increments [pinGeneration], revokes
 *   every existing session, and invokes [sseHub.disconnectAll].
 */
class LanAuthManager(
    val sseHub: LanSseHub = LanSseHub(),
    private val oneTimePin: Boolean = true,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val sessionTtlMillis: Long = DEFAULT_LAN_SESSION_TTL_MILLIS,
    private val maxFailedAttempts: Int = DEFAULT_LAN_MAX_FAILED_ATTEMPTS,
    private val lockoutMillis: Long = DEFAULT_LAN_LOCKOUT_MILLIS,
    private val pinLength: Int = 6,
    private val random: SecureRandom = SecureRandom(),
    private val onPinReset: (() -> Unit)? = null,
) {
    private val lock = Any()
    private val sessions = HashMap<String, LanSession>()
    private var currentPinValue: String = generatePin()
    private var currentGeneration: Long = 1L
    private var pinConsumed: Boolean = false
    private var failedAttempts: Int = 0
    private var lockedUntilMillis: Long = 0L

    val currentPin: String
        get() = synchronized(lock) { currentPinValue }

    val pinGeneration: Long
        get() = synchronized(lock) { currentGeneration }

    val isPinConsumed: Boolean
        get() = synchronized(lock) { pinConsumed }

    val activeSessionCount: Int
        get() = synchronized(lock) {
            pruneExpiredLocked(nowMillis())
            sessions.size
        }

    fun resetPin(): String {
        val newPin = synchronized(lock) {
            currentPinValue = generatePin()
            currentGeneration += 1L
            pinConsumed = false
            failedAttempts = 0
            lockedUntilMillis = 0L
            sessions.clear()
            currentPinValue
        }
        sseHub.disconnectAll()
        onPinReset?.invoke()
        return newPin
    }

    fun revokeAllSessions() {
        synchronized(lock) {
            sessions.clear()
        }
        sseHub.disconnectAll()
    }

    fun exchangePin(candidate: String?): LanAuthResult {
        val now = nowMillis()
        synchronized(lock) {
            pruneExpiredLocked(now)
            if (now < lockedUntilMillis) {
                return LanAuthResult.RateLimited(lockedUntilMillis - now)
            }
            val normalized = candidate?.trim().orEmpty()
            if (normalized.isEmpty() || !constantTimeEquals(normalized, currentPinValue)) {
                failedAttempts += 1
                if (failedAttempts >= maxFailedAttempts) {
                    lockedUntilMillis = now + lockoutMillis
                    failedAttempts = 0
                    return LanAuthResult.RateLimited(lockoutMillis)
                }
                return LanAuthResult.InvalidPin
            }
            if (oneTimePin && pinConsumed) {
                return LanAuthResult.PinAlreadyConsumed
            }
            failedAttempts = 0
            lockedUntilMillis = 0L
            if (oneTimePin) {
                pinConsumed = true
            }
            val session = LanSession(
                token = generateToken(),
                pinGeneration = currentGeneration,
                createdAtMillis = now,
                expiresAtMillis = now + sessionTtlMillis,
            )
            sessions[session.token] = session
            return LanAuthResult.Success(session)
        }
    }

    fun validateSession(token: String?): LanSession? {
        if (token.isNullOrBlank()) return null
        val now = nowMillis()
        synchronized(lock) {
            pruneExpiredLocked(now)
            val matched = sessions.values.firstOrNull { constantTimeEquals(it.token, token) } ?: return null
            if (matched.pinGeneration != currentGeneration || now > matched.expiresAtMillis) {
                sessions.remove(matched.token)
                return null
            }
            return matched
        }
    }

    fun revokeSession(token: String?): Boolean {
        if (token.isNullOrBlank()) return false
        val removedToken = synchronized(lock) {
            val matched = sessions.values.firstOrNull { constantTimeEquals(it.token, token) } ?: return@synchronized null
            sessions.remove(matched.token)
            matched.token
        } ?: return false
        sseHub.disconnectBySession(removedToken)
        return true
    }

    /**
     * Atomically validates [token] and registers the SSE handle under the same
     * lock used by [resetPin], [revokeAllSessions], and [revokeSession], closing
     * the TOCTOU window where a reset could miss an in-flight registration.
     */
    fun registerSseIfValid(
        token: String?,
        send: (event: String, data: String) -> Boolean,
        close: () -> Unit,
    ): Pair<LanSession, SseClientHandle>? {
        if (token.isNullOrBlank()) return null
        val now = nowMillis()
        synchronized(lock) {
            pruneExpiredLocked(now)
            val matched = sessions.values.firstOrNull { constantTimeEquals(it.token, token) } ?: return null
            if (matched.pinGeneration != currentGeneration || now > matched.expiresAtMillis) {
                sessions.remove(matched.token)
                return null
            }
            val handle = sseHub.register(
                sessionToken = matched.token,
                pinGeneration = matched.pinGeneration,
                send = send,
                close = close,
            )
            return matched to handle
        }
    }

    private fun pruneExpiredLocked(now: Long) {
        val iterator = sessions.entries.iterator()
        while (iterator.hasNext()) {
            val session = iterator.next().value
            if (session.pinGeneration != currentGeneration || now > session.expiresAtMillis) {
                iterator.remove()
            }
        }
    }

    private fun generatePin(): String {
        val chars = CharArray(pinLength)
        for (i in 0 until pinLength) {
            chars[i] = ('0' + random.nextInt(10))
        }
        return String(chars)
    }

    private fun generateToken(): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(
            a.toByteArray(Charsets.UTF_8),
            b.toByteArray(Charsets.UTF_8),
        )
    }
}
