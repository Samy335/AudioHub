package com.audiohub.phone

/** One volume slider: the main volume ("master") or one app on the PC. Volume and peak are 0 to 1. */
data class MixerApp(
    val id: String,
    val name: String,
    val volume: Float,
    val mute: Boolean,
    val peak: Float,
    val active: Boolean
)

/** The latest mixer information received from the PC. Written by [MixerClient], read by the screen. */
object MixerState {
    @Volatile var connected = false
    @Volatile var status = "IDLE"
    @Volatile var device = ""
    @Volatile var master = MixerApp("master", "MAIN VOLUME", 0f, false, 0f, true)
    @Volatile var apps: List<MixerApp> = emptyList()
}
