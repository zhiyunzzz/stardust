package com.stardust.app.lan

import com.stardust.app.core.export.JsonValue
import com.stardust.app.core.export.StardustJson
import com.stardust.app.core.theme.ThemeRepository
import com.stardust.app.core.time.AppClock
import com.stardust.app.data.local.StardustDatabase
import com.stardust.app.data.repository.CategoryRepository
import com.stardust.app.data.repository.StarRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

sealed interface LanServerState {
    data object Stopped : LanServerState
    data object Starting : LanServerState
    data class Running(
        val host: String,
        val port: Int,
        val url: String,
        val pin: String,
        val pinGeneration: Long,
        val startedAtMillis: Long,
    ) : LanServerState
    data class Error(val message: String) : LanServerState
}

/**
 * Process-scoped lifecycle coordinator for the embedded LAN workbench server.
 *
 * Uses [isStarting] + [startGeneration] guards so concurrent starts never bind
 * duplicate sockets and a [stop] issued while binding is in flight immediately
 * tears down the late-arriving server without spawning orphaned observers.
 */
class LanServerController(
    private val database: StardustDatabase,
    private val starRepository: StarRepository,
    private val categoryRepository: CategoryRepository,
    private val clock: AppClock,
    private val themeRepository: ThemeRepository,
) {
    private val lock = Any()
    private val observerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: RunningLanServer? = null
    private var authManager: LanAuthManager? = null
    private var starObserverJob: Job? = null
    private var categoryObserverJob: Job? = null
    private var themeObserverJob: Job? = null
    private var isStarting: Boolean = false
    private var startGeneration: Long = 0L

    private val _state = MutableStateFlow<LanServerState>(LanServerState.Stopped)
    val state: StateFlow<LanServerState> = _state.asStateFlow()

    fun reportError(message: String) {
        synchronized(lock) {
            if (server == null && !isStarting) {
                _state.value = LanServerState.Error(message)
            }
        }
    }

    fun start(staticAssetProvider: LanStaticAssetProvider? = null): LanServerState {
        val myGeneration = synchronized(lock) {
            if (server != null || isStarting) return _state.value
            isStarting = true
            startGeneration += 1L
            _state.value = LanServerState.Starting
            startGeneration
        }

        val bindAddress = LanNetworkResolver.discoverBindAddress()
        if (bindAddress == null) {
            return finishStartFailure(
                myGeneration,
                "未检测到可用的局域网网卡，请连接 Wi-Fi 或开启热点后重试",
            )
        }

        val manager = LanAuthManager(nowMillis = clock::nowMillis)
        val mutationService = LanStarMutationService(
            store = RoomLanStarStore(database),
            nowMillis = clock::nowMillis,
        )
        val result = try {
            LanHttpServer.start(
                bindAddress = bindAddress,
                authManager = manager,
                mutationService = mutationService,
                staticAssetProvider = staticAssetProvider,
                nowMillis = clock::nowMillis,
                themeRepository = themeRepository,
            )
        } catch (error: Throwable) {
            return finishStartFailure(
                myGeneration,
                "启动局域网工作台服务失败：${error.message ?: error::class.simpleName}",
            )
        }

        return when (result) {
            is PortBindResult.Exhausted -> finishStartFailure(myGeneration, result.message)
            is PortBindResult.Bound -> {
                val running = result.value
                val startedAt = clock.nowMillis()
                val (committedState, shouldDispose) = synchronized(lock) {
                    if (startGeneration != myGeneration) {
                        _state.value to true
                    } else {
                        isStarting = false
                        server = running
                        authManager = manager
                        startChangeObservers(manager)
                        val runningState = LanServerState.Running(
                            host = running.host,
                            port = running.port,
                            url = running.baseUrl,
                            pin = manager.currentPin,
                            pinGeneration = manager.pinGeneration,
                            startedAtMillis = startedAt,
                        )
                        _state.value = runningState
                        runningState to false
                    }
                }
                if (shouldDispose) {
                    running.stop(gracePeriodMillis = 0L, timeoutMillis = 500L)
                }
                committedState
            }
        }
    }

    fun resetPin(): LanServerState {
        val currentManager = synchronized(lock) { authManager } ?: return _state.value
        val newPin = currentManager.resetPin()
        val generation = currentManager.pinGeneration
        synchronized(lock) {
            val current = _state.value
            if (current is LanServerState.Running) {
                val updated = current.copy(pin = newPin, pinGeneration = generation)
                _state.value = updated
                return updated
            }
            return current
        }
    }

    fun stop() {
        val (toStop, currentAuth, jobs) = synchronized(lock) {
            startGeneration += 1L
            isStarting = false
            val s = server
            val m = authManager
            val obs = listOfNotNull(starObserverJob, categoryObserverJob, themeObserverJob)
            server = null
            authManager = null
            starObserverJob = null
            categoryObserverJob = null
            themeObserverJob = null
            _state.value = LanServerState.Stopped
            Triple(s, m, obs)
        }
        // Revoke sessions and sever SSE synchronously before asynchronous engine shutdown.
        currentAuth?.revokeAllSessions()
        jobs.forEach(Job::cancel)
        if (toStop != null) {
            observerScope.launch {
                toStop.stop(gracePeriodMillis = 100L, timeoutMillis = 500L)
            }
        }
    }

    private fun finishStartFailure(myGeneration: Long, message: String): LanServerState {
        synchronized(lock) {
            if (startGeneration != myGeneration) {
                return _state.value
            }
            isStarting = false
            val errorState = LanServerState.Error(message)
            _state.value = errorState
            return errorState
        }
    }

    private fun startChangeObservers(manager: LanAuthManager) {
        starObserverJob?.cancel()
        categoryObserverJob?.cancel()
        themeObserverJob?.cancel()
        starObserverJob = observerScope.launch {
            starRepository.observeAll().drop(1).collect {
                val payload = StardustJson.stringify(
                    JsonValue.Obj(linkedMapOf("serverTime" to JsonValue.Num(clock.nowMillis().toDouble()))),
                )
                manager.sseHub.broadcast("stars.updated", payload, manager.pinGeneration)
            }
        }
        categoryObserverJob = observerScope.launch {
            categoryRepository.observeAll().drop(1).collect {
                val payload = StardustJson.stringify(
                    JsonValue.Obj(linkedMapOf("serverTime" to JsonValue.Num(clock.nowMillis().toDouble()))),
                )
                manager.sseHub.broadcast("categories.updated", payload, manager.pinGeneration)
            }
        }
        themeObserverJob = observerScope.launch {
            themeRepository.state.drop(1).distinctUntilChangedBy { it.version }.collect { state ->
                val payload = StardustJson.stringify(
                    JsonValue.Obj(
                        linkedMapOf(
                            "event" to JsonValue.Str("theme.updated"),
                            "version" to JsonValue.Num(state.version.toDouble()),
                            "spec" to state.spec.toJson(),
                            "serverTime" to JsonValue.Num(clock.nowMillis().toDouble()),
                        ),
                    ),
                )
                manager.sseHub.broadcast("theme.updated", payload, manager.pinGeneration)
            }
        }
    }
}
