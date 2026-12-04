package com.music.bitchord.desktop

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/** Updates the output pickers when the set of Linux routes changes. */
internal object DesktopLinuxAudioWatcher {

    private const val CARDS = "/proc/asound/cards"
    private const val POLL_MS = 3_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var started = false

    /** Started once per process, from the engine's construction. */
    fun ensureStarted() {
        if (started || !DesktopPlatform.isLinux) return
        started = true
        scope.launch {
            var last = inventory()
            while (true) {
                delay(POLL_MS)
                val now = inventory()
                if (now != last) {
                    last = now
                    DesktopAudioDevices.systemChanged()
                    DesktopTrackLog.log("audio devices changed")
                }
                // A Bluetooth sink-input can appear after playback begins; route it even if
                // the sink inventory itself has not changed.
                DesktopLinuxPulseAudio.route(DesktopAudioDevices.selected.value)
            }
        }
    }

    private fun inventory(): Any = DesktopLinuxPulseAudio.snapshot() ?: readCards()

    /** The cards file's text, normalised so formatting churn does not count as a change. */
    private fun readCards(): String = runCatching {
        File(CARDS).readText().trim().replace(Regex("\\s+"), " ")
    }.getOrDefault("")
}