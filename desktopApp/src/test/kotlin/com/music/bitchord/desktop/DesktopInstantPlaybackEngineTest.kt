package com.music.bitchord.desktop

import com.music.bitchord.data.model.Song
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlin.test.*

/** Real FFmpeg and decode worker with a collecting output (not a claim of audible playback). */
class DesktopInstantPlaybackEngineTest {
    @Test fun `unavailable restored source fails only on play without losing the playhead`() {
        val output = Output(); val requests = CopyOnWriteArrayList<String>()
        val engine = DesktopPlaybackEngine({}, {}, output, null) { song, _, _, _ ->
            requests += song.videoId
            Result.failure(IllegalStateException("unavailable"))
        }.also { engines += it }
        engine.restorePaused(song("unavailable"), 4200)
        assertNull(engine.state.value.error)
        assertTrue(requests.isEmpty())
        assertFalse(output.isOpen)
        engine.play()
        waitFor("source failure") { engine.state.value.error != null }
        assertEquals(listOf("unavailable"), requests.toList())
        assertEquals(4200L, engine.state.value.positionMs)
        assertFalse(output.isOpen)
    }
    @Test fun `restore is rejected after playback selection without interrupting active deck`() {
        val stream = tone(); val output = Output()
        val engine = engine(output) { stream }
        engine.load(song("active"))
        waitFor("active PCM") { output.writes > 0 }
        assertFailsWith<IllegalStateException> { engine.restorePaused(song("stale"), 0) }
        assertEquals("active", engine.state.value.song?.videoId)
        assertTrue(engine.state.value.isPlaying)
    }

    @Test fun `sleep fade scales live PCM independently of volume across output changes and resume`() {
        val stream = tone()
        val output = Output()
        val engine = engine(output) { stream }
        engine.setVolume(.8f)
        engine.load(song("sleep-fade"))
        waitFor("configured gain") { output.lastWriteGain == .8f }

        engine.setSleepTimerGain(.5f)
        waitFor("sleep attenuation") { output.lastWriteGain == .4f }
        assertEquals(.8f, engine.state.value.volume)
        engine.setVolume(.5f)
        waitFor("changed configured volume under fade") { output.lastWriteGain == .25f }

        engine.setOutputPrecision("FLOAT_32")
        waitFor("attenuated PCM after output reopen") {
            output.lastWriteWasFloat && output.lastWriteGain == .25f
        }
        engine.pause()
        engine.setSleepTimerGain(1f)
        assertFalse(engine.state.value.isPlaying)
        assertEquals(.5f, engine.state.value.volume)
        engine.play()
        waitFor("configured volume restored on resume") { output.lastWriteGain == .5f }
    }

    @Test fun `restore rejects obsolete pending selection before it can resolve`() {
        val stream = tone(); val output = Output(); val entered = CountDownLatch(1)
        val engine = engine(output) { entered.countDown(); delay(200); stream }
        engine.load(song("pending"))
        assertFailsWith<IllegalStateException> { engine.restorePaused(song("stale"), 0) }
        assertTrue(entered.await(3, TimeUnit.SECONDS))
        waitFor("selected PCM") { output.writes > 0 }
        assertEquals("pending", engine.state.value.song?.videoId)
    }
    @Test fun `restored metadata and seek stay silent until toggle play`() {
        val stream = tone(); val output = Output(); val requests = CopyOnWriteArrayList<String>()
        val engine = engine(output) { requests += it.videoId; stream }
        engine.restorePaused(song("restored").copy(durationText = "0:06"), 9000)
        assertEquals(6000L, engine.state.value.positionMs)
        assertFalse(engine.state.value.isPlaying)
        assertFalse(engine.state.value.isLoading)
        engine.seekTo(2500)
        assertEquals(2500L, engine.state.value.positionMs)
        assertTrue(requests.isEmpty())
        assertFalse(output.isOpen)
        assertEquals(0, output.writes)
        engine.togglePlayPause()
        waitFor("restored PCM") { output.writes > 0 && engine.state.value.positionMs >= 2400 }
        assertEquals(listOf("restored"), requests.toList())
    }
    @Test fun `resolution failure retains seek edited while loading`() {
        val output = Output(); val entered = CountDownLatch(1)
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        val engine = DesktopPlaybackEngine({}, {}, output, null) { _, _, _, _ ->
            entered.countDown(); release.await()
            Result.failure(IllegalStateException("unavailable"))
        }.also { engines += it }
        engine.restorePaused(song("failed-resolution"), 1200)
        engine.play()
        assertTrue(entered.await(3, TimeUnit.SECONDS))
        engine.seekTo(3400)
        release.complete(Unit)
        waitFor("edited resolution failure") { engine.state.value.error != null }
        assertEquals(3400L, engine.state.value.positionMs)
        assertFalse(engine.state.value.isPlaying)
        assertFalse(output.isOpen)
    }

    @Test fun `restored first play then pause or toggle stays paused after slow resolution`() {
        for (toggle in listOf(false, true)) {
            val stream = tone(); val output = Output(); val entered = CountDownLatch(1)
            val release = kotlinx.coroutines.CompletableDeferred<Unit>()
            val engine = engine(output) { entered.countDown(); release.await(); stream }
            engine.restorePaused(song("paused-$toggle"), 1200)
            engine.play()
            assertTrue(entered.await(3, TimeUnit.SECONDS))
            if (toggle) engine.togglePlayPause() else engine.pause()
            release.complete(Unit)
            waitFor("paused selection installed") { !engine.state.value.isLoading }
            assertFalse(engine.state.value.isPlaying)
            assertEquals(1200L, engine.state.value.positionMs)
            assertEquals(0, output.writes)
            engine.play()
            waitFor("explicit resume PCM") { output.writes > 0 }
        }
    }

    @Test fun `seek during restored resolution is applied before playback`() {
        val stream = tone(); val output = Output(); val entered = CountDownLatch(1)
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        val engine = engine(output) { entered.countDown(); release.await(); stream }
        engine.restorePaused(song("seek-loading"), 1000)
        engine.play()
        assertTrue(entered.await(3, TimeUnit.SECONDS))
        engine.seekTo(3500)
        engine.pause()
        release.complete(Unit)
        waitFor("edited selection installed") { !engine.state.value.isLoading }
        assertEquals(3500L, engine.state.value.positionMs)
        assertEquals(0, output.writes)
        engine.play()
        waitFor("edited PCM") { output.writes > 0 && engine.state.value.positionMs >= 3500 }
    }

    @Test fun `intent changed after decoder open is applied before installation`() {
        val stream = tone(); val output = Output(); val ready = CountDownLatch(1)
        val install = CountDownLatch(1)
        val engine = engine(output) { stream }
        engine.beforeSelectionInstall = {
            ready.countDown()
            check(install.await(5, TimeUnit.SECONDS))
        }
        try {
            engine.restorePaused(song("opened"), 1000)
            engine.play()
            assertTrue(ready.await(3, TimeUnit.SECONDS))
            engine.seekTo(3800)
            engine.togglePlayPause()
        } finally { install.countDown() }
        waitFor("opened selection installed") { !engine.state.value.isLoading }
        assertFalse(engine.state.value.isPlaying)
        assertEquals(3800L, engine.state.value.positionMs)
        assertEquals(0, output.writes)
    }

    @Test fun `obsolete opened selection cannot consume replacement intent`() {
        val stream = tone(); val output = Output(); val ready = CountDownLatch(1)
        val install = CountDownLatch(1); val calls = java.util.concurrent.atomic.AtomicInteger()
        val engine = engine(output) { stream }
        engine.beforeSelectionInstall = {
            if (calls.incrementAndGet() == 1) {
                ready.countDown()
                check(install.await(5, TimeUnit.SECONDS))
            }
        }
        try {
            engine.restorePaused(song("obsolete-opened"), 1000)
            engine.play()
            assertTrue(ready.await(3, TimeUnit.SECONDS))
            engine.load(song("replacement"), startAtMs = 2000)
            engine.seekTo(4100)
            engine.pause()
        } finally { install.countDown() }
        waitFor("replacement installed") { !engine.state.value.isLoading && engine.state.value.song?.videoId == "replacement" }
        assertEquals(4100L, engine.state.value.positionMs)
        assertFalse(engine.state.value.isPlaying)
        assertEquals(0, output.writes)
    }

    @Test fun `decoder fallback retains original and edited restored positions`() {
        for (edit in listOf(false, true)) {
            val stream = tone(); val output = Output(); val fallback = CountDownLatch(1)
            val first = CountDownLatch(1)
            val releaseFirst = kotlinx.coroutines.CompletableDeferred<Unit>()
            val release = kotlinx.coroutines.CompletableDeferred<Unit>()
            val requests = java.util.concurrent.atomic.AtomicInteger()
            val engine = engine(output) {
                if (requests.incrementAndGet() == 1) {
                    first.countDown(); releaseFirst.await(); invalidStream()
                } else {
                    fallback.countDown(); release.await(); stream
                }
            }
            engine.restorePaused(song("fallback-$edit"), 1800)
            engine.play()
            assertTrue(first.await(3, TimeUnit.SECONDS))
            if (edit) engine.seekTo(3600)
            engine.pause()
            releaseFirst.complete(Unit)
            assertTrue(fallback.await(3, TimeUnit.SECONDS))
            release.complete(Unit)
            waitFor("fallback installed") { !engine.state.value.isLoading }
            assertNull(engine.state.value.error)
            assertEquals(if (edit) 3600L else 1800L, engine.state.value.positionMs)
            assertFalse(engine.state.value.isPlaying)
            assertEquals(0, output.writes)
        }
    }

    @Test fun `terminal decoder failure retains latest restored playhead`() {
        for (edit in listOf(false, true)) {
            val output = Output(); val fallback = CountDownLatch(1)
            val release = kotlinx.coroutines.CompletableDeferred<Unit>()
            val requests = java.util.concurrent.atomic.AtomicInteger()
            val bad = invalidStream()
            val engine = engine(output) {
                if (requests.incrementAndGet() > 1) { fallback.countDown(); release.await() }
                bad
            }
            engine.restorePaused(song("failed-$edit"), 1900)
            engine.play()
            assertTrue(fallback.await(3, TimeUnit.SECONDS))
            if (edit) engine.seekTo(3900)
            release.complete(Unit)
            waitFor("terminal decoder failure") { engine.state.value.error != null }
            assertEquals(if (edit) 3900L else 1900L, engine.state.value.positionMs)
            assertFalse(engine.state.value.isPlaying)
            assertFalse(output.isOpen)
        }
    }

    private fun invalidStream(): DesktopStream {
        val file = File.createTempFile("bitchord-invalid-", ".wav").also {
            files += it
            it.writeText("not an audio file")
        }
        return DesktopStream(file.absolutePath)
    }

    private val files = mutableListOf<File>()
    private val engines = mutableListOf<DesktopPlaybackEngine>()
    @AfterTest fun cleanup() {
        engines.forEach { it.shutdown() }
        files.forEach { it.delete() }
        DesktopSleepTimer.cancel()
    }
    private fun song(id: String) = Song(id, id, "test", null)
    private fun tone(seconds: Int = 6, rate: Int = 44100): DesktopStream {
        val pcm = ByteArray(rate * 4 * seconds)
        for (i in pcm.indices step 2) { pcm[i] = 0x40; pcm[i+1] = 0x20 }
        val wav = ByteBuffer.allocate(44 + pcm.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + pcm.size); put("WAVEfmt ".toByteArray())
            putInt(16); putShort(1); putShort(2); putInt(rate); putInt(rate * 4)
            putShort(4); putShort(16); put("data".toByteArray()); putInt(pcm.size); put(pcm)
        }.array()
        val file = File.createTempFile("bitchord-engine-", ".wav").also { files += it; it.writeBytes(wav) }
        return DesktopStream(file.absolutePath)
    }
    private class Output(private val acceleration: Int = 1) : DesktopAudioOutput {
        override var format = DesktopPcmFormat(44100, 2, 2)
        override var gain = 1f
        @Volatile override var isOpen = false
        override val deviceName = "test collector"
        override val bufferBytes = 0
        val rates = CopyOnWriteArrayList<Int>()
        @Volatile var writes = 0
        @Volatile var lastWriteGain = -1f
        @Volatile var lastWriteWasFloat = false
        private var frames = 0L
        override fun isUsingSelection(id: String) = isOpen
        override fun open(requested: DesktopPcmFormat): Result<DesktopPcmFormat> {
            format = requested; isOpen = true; rates += requested.sampleRate
            return Result.success(requested)
        }
        override fun write(samples: FloatArray, count: Int): Int {
            assertTrue(samples.take(count).all { it.isFinite() })
            lastWriteGain = gain
            lastWriteWasFloat = format.isFloat
            Thread.sleep((count.toLong() * 1000 / format.channels / format.sampleRate / acceleration).coerceAtLeast(1))
            frames += count / format.channels; writes++
            return count * format.bytesPerSample
        }
        override fun framesPlayed() = frames
        override fun pause() {}
        override fun resume() {}
        override fun flush() {}
        override fun drain() {}
        override fun close() { isOpen = false }
    }
    private fun waitFor(description: String, condition: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(12)
        while (System.nanoTime() < end) { if (condition()) return; Thread.sleep(10) }
        error("timed out: $description")
    }
    private fun engine(output: Output, ended: () -> Unit = {}, handoff: (Song) -> Unit = {},
        analysis: ((String) -> com.music.bitchord.playback.smart.TrackAnalysis)? = null,
        resolve: suspend (Song) -> DesktopStream): DesktopPlaybackEngine =
        DesktopPlaybackEngine(ended, handoff, output, analysis) { song, _, _, _ -> Result.success(resolve(song)).map { DesktopLiveResolution(it) } }
            .also { engines += it }

    @Test fun `five rapid skips cancel an obsolete resolution and only latest reaches output`() {
        val stream = tone()
        val entered = CountDownLatch(1)
        val resolved = CopyOnWriteArrayList<String>()
        val output = Output()
        val engine = engine(output) { song ->
            if (song.videoId == "slow") { entered.countDown(); delay(10_000) }
            resolved += song.videoId
            stream
        }
        engine.load(song("slow"))
        assertTrue(entered.await(3, TimeUnit.SECONDS))
        repeat(5) { engine.load(song("skip$it")) }
        waitFor("latest PCM") { engine.state.value.song?.videoId == "skip4" && output.writes > 0 }
        assertFalse("slow" in resolved)
        assertEquals("skip4", engine.state.value.song?.videoId)
        assertNull(engine.state.value.error)
    }

    @Test fun `ordinary prefetch is reused on manual next without resolving twice`() {
        val stream = tone()
        val requests = CopyOnWriteArrayList<String>()
        val output = Output()
        val engine = engine(output) { song -> requests += song.videoId; stream }
        engine.load(song("first"))
        waitFor("first PCM") { output.writes > 0 }
        engine.prepareNext(song("second"))
        waitFor("next resolved") { "second" in requests }
        Thread.sleep(300) // Allow the real native decoder to transfer ownership.
        engine.load(song("second"))
        waitFor("prepared selection") { engine.state.value.song?.videoId == "second" && !engine.state.value.isLoading }
        assertEquals(1, requests.count { it == "second" })
        assertNull(engine.state.value.error)
    }

    @Test fun `ordinary automatic handoff negotiates a changed sample rate`() {
        val first = tone(seconds = 3); val next = tone(rate = 48000)
        val output = Output(); val handed = CountDownLatch(1)
        val engine = engine(output, handoff = { handed.countDown() }) { if (it.videoId == "first") first else next }
        engine.load(song("first"))
        waitFor("first PCM") { output.writes > 0 }
        engine.prepareNext(song("second"))
        assertTrue(handed.await(10, TimeUnit.SECONDS))
        waitFor("new sample rate") { 48000 in output.rates }
        assertEquals("second", engine.state.value.song?.videoId)
        assertTrue(engine.state.value.positionMs >= 0)
        assertNull(engine.state.value.error)
    }

    @Test fun `queue change cancels a speculative resolve and does not start it later`() {
        val stream = tone(); val output = Output(); val entered = CountDownLatch(1)
        val resolved = CopyOnWriteArrayList<String>()
        val engine = engine(output) {
            if (it.videoId == "obsolete") { entered.countDown(); delay(10_000) }
            resolved += it.videoId; stream
        }
        engine.load(song("first")); waitFor("first PCM") { output.writes > 0 }
        engine.prepareNext(song("obsolete")); assertTrue(entered.await(4, TimeUnit.SECONDS))
        engine.prepareNext(song("replacement"))
        waitFor("replacement prepared") { "replacement" in resolved }
        assertFalse("obsolete" in resolved)
        assertEquals("first", engine.state.value.song?.videoId)
    }
    @Test fun `seek pause resume speed and output reconfigure still submit valid PCM`() {
        val stream = tone(); val output = Output()
        val engine = engine(output) { stream }
        engine.load(song("first")); waitFor("PCM") { output.writes > 0 }
        engine.pause(); Thread.sleep(150)
        val pausedWrites = output.writes
        Thread.sleep(100); assertEquals(pausedWrites, output.writes)
        engine.seekTo(3000); engine.setPlaybackSpeed(1.25f); engine.play()
        waitFor("seeked output") { output.writes > pausedWrites && engine.state.value.positionMs >= 2800 }
        engine.setOutputPrecision("FLOAT_32")
        waitFor("float route") { output.format.isFloat }
        assertNull(engine.state.value.error)
    }

    @Test fun `crossfade retains the incoming deck and advances queue once`() {
        val stream = tone(seconds = 3); val output = Output(); val handoffs = CopyOnWriteArrayList<String>()
        val engine = engine(output, handoff = { handoffs += it.videoId }) { stream }
        engine.setCrossfadeSeconds(1)
        engine.load(song("first")); waitFor("PCM") { output.writes > 0 }
        engine.prepareNext(song("second"))
        waitFor("crossfade handoff") { "second" in handoffs }
        Thread.sleep(200)
        assertEquals(1, handoffs.count { it == "second" })
        assertNull(engine.state.value.error)
    }

    @Test fun `sleep after track prevents ordinary prefetch bypassing track end`() {
        val stream = tone(seconds = 2); val output = Output(); val ended = CountDownLatch(1)
        val handoffs = CopyOnWriteArrayList<String>(); val requests = CopyOnWriteArrayList<String>()
        val engine = engine(output, ended = { ended.countDown() }, handoff = { handoffs += it.videoId }) {
            requests += it.videoId; stream
        }
        DesktopSleepTimer.startAfterTrack()
        engine.load(song("first")); waitFor("PCM") { output.writes > 0 }
        engine.prepareNext(song("second"))
        assertTrue(ended.await(6, TimeUnit.SECONDS))
        assertFalse("second" in requests)
        assertTrue(handoffs.isEmpty())
    }

    @Test fun `a canceled native network open releases the foreground gate promptly`() {
        val stream = tone(); val output = Output(); val entered = CountDownLatch(1)
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/stall") { exchange ->
            entered.countDown()
            Thread.sleep(3000)
            runCatching { exchange.sendResponseHeaders(503, -1); exchange.close() }
        }
        server.start()
        try {
            val engine = engine(output) {
                if (it.videoId == "stalled") DesktopStream("http://127.0.0.1:${server.address.port}/stall", windowedReads = true)
                else stream
            }
            engine.load(song("stalled")); assertTrue(entered.await(4, TimeUnit.SECONDS))
            val start = System.nanoTime()
            engine.load(song("latest"))
            waitFor("native open canceled") { output.writes > 0 && engine.state.value.song?.videoId == "latest" }
            val elapsedMs = (System.nanoTime()-start)/1_000_000
            assertTrue(elapsedMs < 2000, "canceled HTTP open held the decoder gate for ${elapsedMs}ms")
            assertNull(engine.state.value.error)
        } finally { server.stop(0) }
    }

    @Test fun `an oversized server ignoring ranges falls back to native streaming`() {
        val stream = tone(); val bytes = File(stream.url).readBytes()
        assertTrue(bytes.size > DesktopRangeStream.DEFAULT_WINDOW)
        val output = Output()
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/tone") { exchange ->
            runCatching {
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
        }
        server.start()
        try {
            val engine = engine(output) { DesktopStream("http://127.0.0.1:${server.address.port}/tone", windowedReads = true) }
            engine.load(song("first"))
            waitFor("native fallback PCM") { output.writes > 0 }
            assertNull(engine.state.value.error)
        } finally { server.stop(0) }
    }

    @Test fun `an expired speculative URL is resolved again on selection`() {
        val local = tone(); val bytes = File(local.url).readBytes(); val requests = CopyOnWriteArrayList<String>()
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/tone") { exchange ->
            runCatching {
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
        }
        server.start()
        try {
            val output = Output()
            val engine = engine(output) {
                requests += it.videoId
                if (it.videoId == "first") local else DesktopStream("http://127.0.0.1:${server.address.port}/tone?expire=1")
            }
            engine.load(song("first")); waitFor("first PCM") { output.writes > 0 }
            engine.prepareNext(song("second")); waitFor("expired prepared source") { "second" in requests }
            Thread.sleep(300)
            engine.load(song("second"))
            waitFor("refreshed selection") { requests.count { it == "second" } == 2 && !engine.state.value.isLoading }
            assertNull(engine.state.value.error)
        } finally { server.stop(0) }
    }


    private fun measured(id: String): com.music.bitchord.playback.smart.TrackAnalysis {
        val beat = if (id == "second") 60.0 / 122 else 0.5
        return com.music.bitchord.playback.smart.TrackAnalysis(
            trackId = id, duration = 55.0, bpm = 60 / beat, beatInterval = beat,
            beatConfidence = 0.95, firstBeat = 0.5, audibleStartTime = 0.5,
            mixInTime = 4.5, contentEndTime = 54.0,
            downbeats = generateSequence(0.5) { it + 4 * beat }.takeWhile { it < 55 }.toList(),
        )
    }

    private fun autoMixPlan(): com.music.bitchord.playback.smart.TransitionPlan {
        val planned = com.music.bitchord.playback.smart.planTransition(
            analysis = measured("first"), nextAnalysis = measured("second"),
            currentTrack = com.music.bitchord.playback.smart.TransitionTrackInfo("first", 55_000),
            nextTrack = com.music.bitchord.playback.smart.TransitionTrackInfo("second", 55_000),
            duration = 55.0, mode = com.music.bitchord.playback.smart.CrossfadeMode.SMART, advanced = true,
        )
        return planned
    }

    private fun autoMixStartMs(): Long = ((autoMixPlan().transitionStart - 1.0) * 1000).toLong()

    @Test fun `analysed AutoMix pauses and a seek before handoff cancels the old overlap`() {
        val stream = tone(seconds = 55)
        val output = Output()
        val engine = engine(output, analysis = ::measured) { stream }
        engine.setAutomixEnabled(true)
        engine.load(song("first")); waitFor("first PCM") { output.writes > 0 }
        engine.prepareNext(song("second"))
        Thread.sleep(300)
        engine.seekTo(autoMixStartMs())
        waitFor("musical overlap") { engine.state.value.mixing }
        engine.pause(); Thread.sleep(150)
        val stopped = output.writes
        Thread.sleep(100); assertEquals(stopped, output.writes)
        engine.seekTo(1000); engine.play()
        waitFor("outgoing seek after cancelled overlap") {
            engine.state.value.song?.videoId == "first" && engine.state.value.positionMs in 900..4000 &&
                !engine.state.value.mixing && output.writes > stopped
        }
        assertNull(engine.state.value.error)
    }

    @Test fun `analysed AutoMix promotes once and continues from the incoming cue`() {
        val stream = tone(seconds = 55)
        val output = Output()
        val handoffs = CopyOnWriteArrayList<String>()
        val engine = engine(output, handoff = { handoffs += it.videoId }, analysis = ::measured) { stream }
        engine.setAutomixEnabled(true)
        engine.load(song("first")); waitFor("first PCM") { output.writes > 0 }
        engine.prepareNext(song("second")); Thread.sleep(300)
        engine.seekTo(autoMixStartMs())
        waitFor("musical overlap") { engine.state.value.mixing }
        val planned = autoMixPlan()
        val completedPosition = ((planned.incomingCueTime + planned.fadeSeconds * planned.incomingPlaybackRate) * 1000).toLong() - 500
        waitFor("completed musical overlap") {
            engine.state.value.song?.videoId == "second" && !engine.state.value.mixing &&
                engine.state.value.positionMs >= completedPosition
        }
        assertEquals(1, handoffs.count { it == "second" })
        assertTrue(engine.state.value.positionMs > 1000)
        val writes = output.writes
        waitFor("incoming PCM continues") { output.writes > writes + 2 }
        assertNull(engine.state.value.error)
    }

    @Test fun `unchanged queue updates preserve the prepared incoming decoder during AutoMix`() {
        val stream = tone(seconds = 55)
        val output = Output(acceleration = 4)
        val requests = CopyOnWriteArrayList<String>()
        val handoffs = CopyOnWriteArrayList<String>()
        val engine = engine(output, handoff = { handoffs += it.videoId }, analysis = ::measured) {
            requests += it.videoId; stream
        }
        engine.setAutomixEnabled(true)
        engine.load(song("first")); waitFor("first PCM") { output.writes > 0 }
        engine.prepareNext(song("second")); waitFor("incoming resolve") { "second" in requests }
        Thread.sleep(150)
        engine.seekTo(autoMixStartMs())
        waitFor("active AutoMix") { engine.state.value.mixing }
        repeat(5) {
            engine.setAutomixEnabled(true)
            engine.setCrossfadeSeconds(0)
            engine.prepareNext(song("second"))
        }
        waitFor("same incoming handoff") { "second" in handoffs }
        assertEquals(1, requests.count { it == "second" }, "unchanged queue updates reopened the incoming deck")
        assertEquals(1, handoffs.count { it == "second" })
        assertNull(engine.state.value.error)
    }

    @Test fun `AutoMix continues through six consecutive tracks and deferred queue handoffs`() {
        val stream = tone(seconds = 55)
        val output = Output(acceleration = 20)
        val order = (0..5).map { "chain-$it" }
        val handoffs = CopyOnWriteArrayList<String>()
        val resolved = CopyOnWriteArrayList<String>()
        lateinit var player: DesktopPlaybackEngine
        player = engine(output, handoff = { selected ->
            handoffs += selected.videoId
            val index = order.indexOf(selected.videoId)
            // Like the real UI, queue preparation occurs at the midpoint while the old
            // outgoing deck is still being retired, so this request must be deferred.
            player.prepareNext(order.getOrNull(index + 1)?.let(::song))
        }, analysis = ::measured) { selected -> resolved += selected.videoId; stream }
        player.setAutomixEnabled(true)
        player.load(song(order.first()))
        waitFor("chain starts") { output.writes > 0 }
        player.prepareNext(song(order[1]))
        for (next in order.drop(1)) {
            waitFor("handoff to $next") { next in handoffs }
            assertNull(player.state.value.error)
        }
        assertEquals(order.drop(1), handoffs.toList())
        order.drop(1).forEach { id -> assertEquals(1, resolved.count { it == id }, "reopened $id") }
        waitFor("sixth track still playing") { player.state.value.song?.videoId == order.last() && player.state.value.positionMs > 1000 }
        assertNull(player.state.value.error)
    }
}
