package com.music.bitchord.desktop

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The sleep timer's two modes and the boundary between them.
 *
 * A timer that quietly does not run is indistinguishable from one that has not
 * fired yet, so its state has to be checkable rather than watched.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DesktopSleepTimerTest {

    @AfterTest
    fun tearDown() = DesktopSleepTimer.cancel()

    @Test
    fun nothingIsSetUntilSomethingStartsIt() {
        DesktopSleepTimer.cancel()
        assertNull(DesktopSleepTimer.minutes.value)
        assertNull(DesktopSleepTimer.remainingMs())
        assertFalse(DesktopSleepTimer.afterTrack.value)
        assertFalse(DesktopSleepTimer.isExpired())
    }

    @Test
    fun aDurationCountsDownFromWhatWasAsked() {
        DesktopSleepTimer.start(30)
        assertEquals(30, DesktopSleepTimer.minutes.value)
        val remaining = DesktopSleepTimer.remainingMs()!!
        // Within a second of the full half hour, and never over it.
        assertTrue(remaining in 29 * 60_000L..30 * 60_000L, "remaining was $remaining")
        assertFalse(DesktopSleepTimer.isExpired())
    }

    @Test
    fun theTwoModesDisplaceEachOther() {
        // Both at once has no meaning: one stops at a time, the other at the end
        // of the track, and the UI shows a single line either way.
        DesktopSleepTimer.start(15)
        DesktopSleepTimer.startAfterTrack()
        assertTrue(DesktopSleepTimer.afterTrack.value)
        assertNull(DesktopSleepTimer.minutes.value)
        assertNull(DesktopSleepTimer.remainingMs())

        DesktopSleepTimer.start(15)
        assertFalse(DesktopSleepTimer.afterTrack.value)
        assertEquals(15, DesktopSleepTimer.minutes.value)
    }

    @Test
    fun cancellingClearsBoth() {
        DesktopSleepTimer.startAfterTrack()
        DesktopSleepTimer.cancel()
        assertFalse(DesktopSleepTimer.afterTrack.value)
        assertNull(DesktopSleepTimer.minutes.value)
    }

    @Test
    fun aTimerOfNoLengthIsRefusedRatherThanFiringAtOnce() {
        assertFailsWith<IllegalArgumentException> { DesktopSleepTimer.start(0) }
        assertFailsWith<IllegalArgumentException> { DesktopSleepTimer.start(-5) }
    }

    @Test
    fun everyPresetIsAUsableDuration() {
        assertEquals(listOf(15, 30, 45, 60), DesktopSleepTimer.presets)
        DesktopSleepTimer.presets.forEach { DesktopSleepTimer.start(it) }
    }

    @Test
    fun fixedTimerFadesLinearlyForThirtySecondsAndPausesBeforeRestoringGain() = runTest {
        val gains = mutableListOf<Float>()
        val pauses = mutableListOf<Float>()
        observeFade(true, gains) { pauses += gains.last() }
        DesktopSleepTimer.startAt(1, nowNanos())
        advanceTimeBy(29_999)
        runCurrent()
        assertTrue(gains.isEmpty())
        advanceTimeBy(1)
        runCurrent()
        assertEquals(1f, gains.last())
        advanceTimeBy(15_000)
        runCurrent()
        assertEquals(.5f, gains.last())
        assertTrue(pauses.isEmpty())
        advanceTimeBy(15_000)
        runCurrent()
        assertEquals(listOf(0f), pauses)
        assertEquals(1f, gains.last())
        assertNull(DesktopSleepTimer.minutes.value)
    }

    @Test
    fun replacingOrCancelingAFadeRestoresGainWithoutAPause() = runTest {
        val gains = mutableListOf<Float>()
        var pauses = 0
        observeFade(true, gains) { pauses++ }
        DesktopSleepTimer.startAt(1, nowNanos())
        advanceTimeBy(45_000)
        runCurrent()
        assertEquals(.5f, gains.last())
        DesktopSleepTimer.startAt(1, nowNanos())
        runCurrent()
        assertEquals(1f, gains.last())
        advanceTimeBy(40_000)
        runCurrent()
        assertEquals(2f / 3f, gains.last())
        DesktopSleepTimer.startAfterTrack()
        runCurrent()
        assertEquals(1f, gains.last())
        advanceTimeBy(40_000)
        runCurrent()
        assertEquals(0, pauses)
        assertTrue(DesktopSleepTimer.afterTrack.value)

        DesktopSleepTimer.startAt(1, nowNanos())
        advanceTimeBy(45_000)
        runCurrent()
        assertEquals(.5f, gains.last())
        DesktopSleepTimer.cancel()
        runCurrent()
        assertEquals(1f, gains.last())
        advanceTimeBy(45_000)
        runCurrent()
        assertEquals(0, pauses)
    }

    @Test
    fun switchingOffTheFadeDoesNotChangeTheDeadline() = runTest {
        val gains = mutableListOf<Float>()
        var pauses = 0
        val watcher = observeFade(true, gains) { pauses++ }
        DesktopSleepTimer.startAt(1, nowNanos())
        advanceTimeBy(45_000)
        runCurrent()
        assertEquals(.5f, gains.last())

        watcher.cancelAndJoin()
        assertEquals(1f, gains.last())
        val count = gains.size
        observeFade(false, gains) { pauses++ }
        advanceTimeBy(14_999)
        runCurrent()
        assertEquals(0, pauses)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(1, pauses)
        assertEquals(count, gains.size)
    }

    private fun TestScope.nowNanos(): Long = testScheduler.currentTime * 1_000_000L

    private fun TestScope.observeFade(fade: Boolean, gains: MutableList<Float>, pause: () -> Unit) =
        backgroundScope.launch { DesktopSleepTimer.watch(fade, { gains += it }, pause, { nowNanos() }) }

}
