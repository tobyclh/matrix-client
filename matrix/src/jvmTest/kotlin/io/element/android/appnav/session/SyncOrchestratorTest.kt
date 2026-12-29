package io.element.android.appnav.session

import chat.schildi.matrixsdk.ScSyncOrchestrationAppStateProvider
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.sync.SyncService
import io.element.android.libraries.matrix.api.sync.SyncState
import io.element.android.services.analytics.api.AnalyticsService
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class SyncOrchestratorTest {
    @Test
    fun backgroundRestoreSyncsOnceThenGoesIdleUntilForeground() = runTest {
        val app = object : ScSyncOrchestrationAppStateProvider {
            override val isAppActive = MutableStateFlow(false)
            override val isNetworkAvailable = MutableStateFlow(true)
        }
        val calls = mutableListOf<String>()
        val sync = object : SyncService {
            override val syncState = MutableStateFlow(SyncState.Idle)
            override val isOnline = MutableStateFlow(true)

            override suspend fun startSync(): Result<Unit> {
                calls += "start"
                syncState.value = SyncState.Running
                return Result.success(Unit)
            }

            override suspend fun stopSync(): Result<Unit> {
                calls += "stop"
                syncState.value = SyncState.Idle
                return Result.success(Unit)
            }
        }
        val type = MatrixClient::class.java
        val client = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
            when (method.name) {
                "getSyncService" -> sync
                "isShuttingDown" -> false
                else -> error("Unexpected client call: ${method.name}")
            }
        } as MatrixClient
        val dispatcher = StandardTestDispatcher(testScheduler)
        val orchestrator = SyncOrchestrator(
            client, backgroundScope, app, CoroutineDispatchers.Default.copy(io = dispatcher), AnalyticsService,
        )
        orchestrator.start()
        orchestrator.start()
        assertEquals(emptyList(), calls)
        runCurrent()
        assertEquals(listOf("start"), calls)
        advanceTimeBy(60_000)
        assertEquals(listOf("start", "stop"), calls)
        app.isAppActive.value = true
        runCurrent()
        assertEquals(listOf("start", "stop", "start"), calls)
    }
}
