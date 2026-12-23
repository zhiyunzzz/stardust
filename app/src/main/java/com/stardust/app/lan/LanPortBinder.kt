package com.stardust.app.lan

import java.net.BindException

const val LAN_PORT_MIN = 8765
const val LAN_PORT_MAX = 8775

sealed interface PortBindResult<out T> {
    data class Bound<T>(val port: Int, val value: T) : PortBindResult<T>
    data class Exhausted(
        val portsTried: IntRange,
        val lastError: Throwable?,
    ) : PortBindResult<Nothing> {
        val message: String
            get() = "端口 ${portsTried.first}..${portsTried.last} 均已被占用，无法启动局域网工作台服务" +
                (lastError?.message?.takeIf { it.isNotBlank() }?.let { "（$it）" }.orEmpty())
    }
}

/**
 * Walks [ports] sequentially until [attempt] succeeds. Only bind failures
 * advance to the next port; unexpected configuration or startup exceptions are
 * rethrown immediately so real errors are never masked.
 */
object LanPortBinder {
    fun <T> bindFirstAvailablePort(
        ports: IntRange = LAN_PORT_MIN..LAN_PORT_MAX,
        isBindFailure: (Throwable) -> Boolean = ::isPortBindFailure,
        attempt: (Int) -> T,
    ): PortBindResult<T> {
        require(!ports.isEmpty()) { "Port range must not be empty" }
        var lastError: Throwable? = null
        for (port in ports) {
            try {
                return PortBindResult.Bound(port = port, value = attempt(port))
            } catch (error: Throwable) {
                if (!isBindFailure(error)) throw error
                lastError = error
            }
        }
        return PortBindResult.Exhausted(portsTried = ports, lastError = lastError)
    }

    fun isPortBindFailure(error: Throwable): Boolean {
        val seen = HashSet<Throwable>()
        var cursor: Throwable? = error
        while (cursor != null && seen.add(cursor)) {
            if (cursor is BindException) return true
            cursor = cursor.cause
        }
        return false
    }
}
