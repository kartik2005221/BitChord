package com.music.bitchord.desktop

import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopLinuxPulseAudioTest {
    @Test
    fun filtersUnavailablePortsAndStreamsAndKeepsOneRowPerSink() {
        val sinks = DesktopLinuxPulseAudio.parseSinks(
            """
            [
              {
                "name": "alsa_output.pci.analog-stereo",
                "description": "Built-in Audio Analog Stereo",
                "active_port": "analog-output-speaker",
                "ports": [
                  {"name": "analog-output-speaker", "type": "Speaker", "availability": "availability unknown"},
                  {"name": "analog-output-headphones", "type": "Headphones", "availability": "not available"}
                ]
              },
              {"name": "alsa_output.pci.analog-stereo", "description": "Duplicate"},
              {
                "name": "alsa_output.pci.hdmi",
                "description": "HDMI",
                "active_port": "hdmi-output-0",
                "ports": [{"name": "hdmi-output-0", "type": "HDMI", "availability": "not available"}]
              },
              {
                "name": "alsa_playback.BitChord",
                "description": "BitChord stream",
                "properties": {"media.class": "Stream/Output/Audio"}
              },
              {"name": "bluez_output.a2dp", "description": "Bluetooth headphones", "ports": []}
            ]
            """.trimIndent(),
        )
        assertEquals(
            listOf("pulse-sink:alsa_output.pci.analog-stereo", "pulse-sink:bluez_output.a2dp"),
            sinks.map(DesktopAudioDevice::id),
        )
        assertEquals(listOf("Speakers", "Bluetooth headphones"), sinks.map(DesktopAudioDevice::name))
    }

    @Test
    fun connectedHdmiAndPortChangesHaveFriendlyNames() {
        val sinks = DesktopLinuxPulseAudio.parseSinks(
            """
            [
              {
                "name": "analog",
                "active_port": "headset",
                "ports": [{"name": "headset", "type": "Headphones", "availability": "available"}]
              },
              {
                "name": "hdmi",
                "active_port": "hdmi-output-0",
                "ports": [
                  {"name": "hdmi-output-0", "type": "HDMI", "description": "Desk monitor", "availability": "available"}
                ]
              }
            ]
            """.trimIndent(),
        )
        assertEquals(listOf("Headphones", "Desk monitor"), sinks.map(DesktopAudioDevice::name))
    }
}
