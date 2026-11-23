package com.audiohub.phone

import android.graphics.Bitmap

/** One volume slider: the main volume ("master") or one app on the PC. Volume and peak are 0 to 1. */
data class MixerApp(
    val id: String,
    val name: String,
    val volume: Float,
    val mute: Boolean,
    val peak: Float,
    val active: Boolean
)

/** One active media playback session from Windows SMTC (Spotify, YouTube, VLC, etc.). */
data class MediaInfo(
    val id: String = "",
    val app: String = "",
    val emblem: String = "none",
    val mixerId: String = "",
    val title: String = "",
    val artist: String = "",
    val playing: Boolean = false,
    val artHash: String = "",
    val art: Bitmap? = null
)

/** The latest mixer + media information received from the PC. Written by [MixerClient], read by the screen. */
object MixerState {
    @Volatile var connected = false
    @Volatile var status = "IDLE"
    @Volatile var device = ""
    @Volatile var powerAllowed = true
    @Volatile var master = MixerApp("master", "MAIN VOLUME", 0f, false, 0f, true)
    @Volatile var apps: List<MixerApp> = emptyList()
    @Volatile var mediaSessions: List<MediaInfo> = emptyList()
}
