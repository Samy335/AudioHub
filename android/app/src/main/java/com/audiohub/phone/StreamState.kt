package com.audiohub.phone

/**
 * Shared, thread-safe snapshot of what the streams are doing.
 * The service and streamers write to it; the screen reads it a few times per second.
 */
object StreamState {
    @Volatile var onAudioTab = true

    @Volatile var sysRunning = false
    @Volatile var micRunning = false
    @Volatile var pcRunning = false

    @Volatile var sysStatus = "IDLE"
    @Volatile var micStatus = "IDLE"
    @Volatile var pcStatus = "IDLE"

    @Volatile var sysLevel = 0f
    @Volatile var micLevel = 0f
    @Volatile var pcLevel = 0f
}
