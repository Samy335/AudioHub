package com.audiohub.phone

import android.content.Context
import android.util.Base64
import java.security.SecureRandom

/**
 * The PC this phone talks to: its address and name, plus this phone's pairing identity.
 * Shared by the screen, the mixer and the streaming service, so when the PC's address changes and the
 * app finds it again, everything follows.
 */
class PcStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("audiohub", Context.MODE_PRIVATE)

    var host: String
        get() = prefs.getString("host", "") ?: ""
        set(value) {
            prefs.edit().putString("host", value.trim()).apply()
        }

    var name: String
        get() = prefs.getString("pcName", "") ?: ""
        set(value) {
            prefs.edit().putString("pcName", value).apply()
        }

    /** This phone's id: 16 random bytes made on first use and kept. */
    val deviceId: ByteArray
        @Synchronized get() {
            val saved = prefs.getString("deviceId", null)
            if (saved != null) {
                val bytes = Base64.decode(saved, Base64.NO_WRAP)
                if (bytes.size == 16) return bytes
            }
            val fresh = ByteArray(16).also { SecureRandom().nextBytes(it) }
            prefs.edit().putString("deviceId", Base64.encodeToString(fresh, Base64.NO_WRAP)).apply()
            return fresh
        }

    /** The secret made while pairing, or null when this phone is not paired. */
    var key: ByteArray?
        get() = prefs.getString("key", null)?.let { Base64.decode(it, Base64.NO_WRAP) }
        set(value) {
            val editor = prefs.edit()
            if (value == null) editor.remove("key") else editor.putString("key", Base64.encodeToString(value, Base64.NO_WRAP))
            editor.apply()
        }

    /** Turn the phone's own speaker down while streaming phone audio to the PC. */
    var quietPhone: Boolean
        get() = prefs.getBoolean("quietPhone", false)
        set(value) {
            prefs.edit().putBoolean("quietPhone", value).apply()
        }

    /** Show live LED audio level meters (turn OFF to save battery, phone CPU, and Wi-Fi traffic). */
    var visualizers: Boolean
        get() = prefs.getBoolean("visualizers", true)
        set(value) {
            prefs.edit().putBoolean("visualizers", value).apply()
        }

    /** Reduce mixer/media sync frequency and skip album artwork downloads to save battery & network. */
    var lowPowerMode: Boolean
        get() = prefs.getBoolean("lowPowerMode", false)
        set(value) {
            prefs.edit().putBoolean("lowPowerMode", value).apply()
        }

    /** Retro CRT scanline overlay (turn OFF to save GPU/battery). */
    var scanlines: Boolean
        get() = prefs.getBoolean("scanlines", true)
        set(value) {
            prefs.edit().putBoolean("scanlines", value).apply()
        }

    /** Encrypt Wi-Fi audio streams with fast hardware AES-128-CTR (turn OFF for raw PCM on trusted Wi-Fi). */
    var encryptAudio: Boolean
        get() = prefs.getBoolean("encryptAudio", true)
        set(value) {
            prefs.edit().putBoolean("encryptAudio", value).apply()
        }

    /** Optional tab visibility toggles so users can hide features they don't use. */
    var showTabMixer: Boolean
        get() = prefs.getBoolean("showTabMixer", true)
        set(value) { prefs.edit().putBoolean("showTabMixer", value).apply() }

    var showTabMedia: Boolean
        get() = prefs.getBoolean("showTabMedia", true)
        set(value) { prefs.edit().putBoolean("showTabMedia", value).apply() }

    var showTabDeck: Boolean
        get() = prefs.getBoolean("showTabDeck", true)
        set(value) { prefs.edit().putBoolean("showTabDeck", value).apply() }

    var showTabDiscord: Boolean
        get() = prefs.getBoolean("showTabDiscord", true)
        set(value) { prefs.edit().putBoolean("showTabDiscord", value).apply() }

    var showTabPower: Boolean
        get() = prefs.getBoolean("showTabPower", true)
        set(value) { prefs.edit().putBoolean("showTabPower", value).apply() }

    val paired: Boolean get() = key != null

    /** Forgets the pairing (the PC refused this phone, or it was forgotten on the PC). */
    fun clearKey() {
        key = null
    }
}
