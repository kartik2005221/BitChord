package com.music.bitchord.desktop

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.prefs.Preferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class DesktopBackgroundNetworkTest {
    @Test
    fun disabledPartyHealthSkipsAddressChangesAndLeavesExplicitTestAvailable() = runBlocking {
        val previousServer = DesktopListenTogether.customServerUrl.value
        val previousAuto = DesktopListenTogether.automaticHealthCheck.value
        val calls = LinkedBlockingQueue<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/healthz") { exchange ->
            exchange.use {
                calls.add("${it.requestMethod} ${it.requestURI}")
                val body = """{"ok":true}""".toByteArray()
                it.sendResponseHeaders(200, body.size.toLong())
                it.responseBody.write(body)
            }
        }
        server.start()
        try {
            DesktopListenTogether.setAutomaticHealthCheck(false)
            DesktopListenTogether.setCustomServerUrl("http://127.0.0.1:${server.address.port}").getOrThrow()
            assertEquals(DesktopListenTogether.Health.UNCHECKED, DesktopListenTogether.serverStatus.value.health)
            assertNull(calls.poll(300, TimeUnit.MILLISECONDS))
            DesktopListenTogether.refreshServerHealth()
            withTimeout(5_000) {
                DesktopListenTogether.serverStatus.first { it.health == DesktopListenTogether.Health.ONLINE }
            }
            assertEquals("GET /healthz", calls.poll())
            DesktopListenTogether.setAutomaticHealthCheck(true)
            withTimeout(5_000) {
                DesktopListenTogether.serverStatus.first { it.health == DesktopListenTogether.Health.ONLINE }
            }
            assertEquals("GET /healthz", calls.poll())
        } finally {
            DesktopListenTogether.setAutomaticHealthCheck(false)
            DesktopListenTogether.setCustomServerUrl(previousServer).getOrThrow()
            DesktopListenTogether.setAutomaticHealthCheck(previousAuto)
            server.stop(0)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun updateStartupIsOptInAndTurningOffCancelsOnlyAutomaticChecks() = runTest {
        val prefs = Preferences.userRoot().node("bitchord-updater-privacy-${System.nanoTime()}")
        val directory = createTempDirectory("bitchord-updater-privacy")
        val began = CompletableDeferred<Unit>()
        var calls = 0
        val service = DesktopUpdateService(
            installation = UpdateInstallation(UpdateFormat.UNKNOWN),
            discover = { _, _ ->
                calls++
                if (calls == 1) {
                    began.complete(Unit)
                    awaitCancellation()
                }
                null
            },
            persistence = DesktopPersistence(prefs),
            scope = backgroundScope,
            directory = directory,
        )
        try {
            assertFalse(service.autoCheck.value)
            service.startup()
            advanceUntilIdle()
            assertEquals(0, calls)
            assertEquals(UpdatePhase.IDLE, service.state.value.phase)

            service.setAuto(true)
            service.startup()
            began.await()
            service.setAuto(false)
            assertEquals(UpdatePhase.IDLE, service.state.value.phase)

            service.check()
            assertEquals(UpdatePhase.UP_TO_DATE, service.state.first { it.phase == UpdatePhase.UP_TO_DATE }.phase)
            assertEquals(2, calls)
        } finally {
            // Pending preference writes run on the IO dispatcher and use a test-local node.
            directory.toFile().deleteRecursively()
        }
    }
}
