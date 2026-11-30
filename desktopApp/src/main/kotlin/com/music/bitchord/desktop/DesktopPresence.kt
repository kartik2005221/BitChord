package com.music.bitchord.desktop

import com.music.bitchord.data.presence.Presence
import com.music.bitchord.data.presence.PresencePlatform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.prefs.Preferences

/**
 * Counts this PC toward the live open-app figure while the window is showing,
 * minimized included. Closed to the tray, it stops counting, the same as a
 * phone with BitChord in the background.
 */
internal object DesktopPresence {
    private const val KEY_INSTALL_ID = "presence_install_id"
    private val preferences = Preferences.userRoot().node("com.music.bitchord.desktop")

    private val persistence = DesktopPersistence(preferences)
    private val consent = MutableStateFlow(persistence.boolean("presence_reporting", false))
    val enabled = consent.asStateFlow()
    private val scope = CoroutineScope(Dispatchers.Default)
    private var reporting: Presence? = null
    private var observer: Job? = null

    @Synchronized
    fun install() {
        if (consent.value) start()
        Runtime.getRuntime().addShutdownHook(Thread({
            synchronized(this) { reporting }?.closeBlocking()
        }, "bitchord-presence-close"))
    }

    @Synchronized
    fun setEnabled(value: Boolean) {
        if (consent.value == value) return
        if (!value) {
            reporting?.stop()
            reporting = null
            observer?.cancel()
            observer = null
        }
        persistence.saveBoolean("presence_reporting", value)
        consent.value = value
        if (value) start()
    }

    private fun start() {
        if (reporting != null) return
        val presence = Presence(PresencePlatform.Pc, installId())
        reporting = presence
        observer = scope.launch { DesktopWindowVisibility.visible.collect(presence::setOpen) }
    }

    /** Random and local to this install: not the machine, and not the account. */
    private fun installId(): String {
        preferences.get(KEY_INSTALL_ID, null)?.let { return it }
        val id = UUID.randomUUID().toString()
        preferences.put(KEY_INSTALL_ID, id)
        runCatching { preferences.flush() }
        return id
    }
}
