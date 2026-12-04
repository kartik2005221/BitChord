package com.music.bitchord.desktop

import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * PipeWire's PulseAudio compatibility API exposes real desktop sinks (including Bluetooth),
 * unlike Java Sound's ALSA mixer inventory. All commands are best-effort: machines without
 * pactl retain the original Java Sound path.
 */
internal object DesktopLinuxPulseAudio {
    const val PREFIX = "pulse-sink:"
    private val processId = ProcessHandle.current().pid().toString()

    private fun command(vararg args: String): String? = runCatching {
        val builder = ProcessBuilder(listOf("pactl") + args.toList())
            .redirectError(ProcessBuilder.Redirect.DISCARD)
        builder.environment()["LC_ALL"] = "C"
        val process = builder.start()
        try {
            val output = CompletableFuture.supplyAsync {
                process.inputStream.bufferedReader().use { it.readText() }
            }
            if (!process.waitFor(1500, TimeUnit.MILLISECONDS) || process.exitValue() != 0) {
                return@runCatching null
            }
            output.get(500, TimeUnit.MILLISECONDS)
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
    }.getOrNull()

    fun sinks(): List<DesktopAudioDevice>? = command("--format=json", "list", "sinks")
        ?.let { runCatching { parseSinks(it) }.getOrNull() }

    internal fun parseSinks(listing: String): List<DesktopAudioDevice> {
        val sinks = Json.parseToJsonElement(listing) as JsonArray
        return sinks.mapNotNull { entry ->
            val sink = entry as? JsonObject ?: return@mapNotNull null
            val name = sink.text("name") ?: return@mapNotNull null
            val properties = sink["properties"] as? JsonObject
            if (properties?.text("media.class") in setOf("Stream/Output/Audio", "Audio/Source")) {
                return@mapNotNull null
            }
            // Follow port availability. An unknown port is normal for built-in
            // speakers, USB devices or Bluetooth without jack detection.
            val ports = (sink["ports"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
            val usable = ports.filter { it.text("availability") !in setOf("not available", "no") }
            if (ports.isNotEmpty() && usable.isEmpty()) return@mapNotNull null
            val active = usable.firstOrNull { it.text("name") == sink.text("active_port") }
            val label = when (active?.text("type")) {
                "Speaker" -> "Speakers"
                "Headphones" -> "Headphones"
                else -> active?.text("description") ?: sink.text("description") ?: name
            }
            DesktopAudioDevice(PREFIX + name, label, "PipeWire / PulseAudio")
        }.distinctBy { it.id }
    }

    private fun JsonObject.text(key: String): String? =
        (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }

    /** Moves only streams owned by this app process, never other applications' audio. */
    fun route(selectedId: String) {
        val destination = if (selectedId.startsWith(PREFIX)) {
            selectedId.removePrefix(PREFIX)
        } else if (selectedId.isEmpty()) {
            command("get-default-sink")?.trim()?.takeIf { it.isNotEmpty() }
        } else null
        if (destination == null) return
        val sinkIndex = command("list", "short", "sinks")
            ?.lineSequence()
            ?.map { it.split('\t') }
            ?.firstOrNull { it.size > 1 && it[1] == destination }
            ?.firstOrNull()
        val inputs = command("list", "sink-inputs") ?: return
        val sections = Regex("(?m)^Sink Input #").split(inputs).drop(1)
        sections.forEach { section ->
            val inputId = section.takeWhile { it.isDigit() }
            if (inputId.isEmpty()) return@forEach
            val pid = Regex("application\\.process\\.id\\s*=\\s*\\\"(\\d+)\\\"")
                .find(section)?.groupValues?.get(1)
            val currentSink = Regex("(?m)^\\s*Sink: (\\d+)")
                .find(section)?.groupValues?.get(1)
            if (pid == processId && (sinkIndex == null || currentSink != sinkIndex)) {
                command("move-sink-input", inputId, destination)
            }
        }
    }

    fun snapshot(): List<DesktopAudioDevice>? = sinks()?.sortedBy { it.id }
}
