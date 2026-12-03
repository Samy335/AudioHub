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

    /** Retro CRT scanline overlay (off by default in modern UI; toggleable in Settings). */
    var scanlines: Boolean
        get() = prefs.getBoolean("scanlines", false)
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

    /** Selected modern design architecture id (8 designs). */
    var designId: String
        get() = prefs.getString("designId", "liquid-studio") ?: "liquid-studio"
        set(value) { prefs.edit().putString("designId", value).apply() }

    /** Selected UI color palette id (14 modern dark & light palettes). */
    var themeId: String
        get() = prefs.getString("themeId", "glacier") ?: "glacier"
        set(value) { prefs.edit().putString("themeId", value).apply() }

    /** Liquid Glass intensity: "accent" (Here & There), "full" (Full Glass), or "matte" (Solid Matte). */
    var glassMode: String
        get() = prefs.getString("glassMode", "accent") ?: "accent"
        set(value) { prefs.edit().putString("glassMode", value).apply() }

    /** Media timeline progress bar style ("pacman", "ghost", "cat", "rocket", "shark", "custom", "simple", "glass", "waveform", "squiggle"). */
    var timelineStyle: String
        get() = prefs.getString("timelineStyle", "pacman") ?: "pacman"
        set(value) { prefs.edit().putString("timelineStyle", value).apply() }

    /** Custom emoji or symbol used when timelineStyle == "custom". */
    var timelineCustomChar: String
        get() = prefs.getString("timelineCustomChar", "⚡") ?: "⚡"
        set(value) { prefs.edit().putString("timelineCustomChar", value.ifBlank { "⚡" }).apply() }

    /** Trail style behind the custom character ("dots", "rainbow", "glass", "simple"). */
    var timelineCustomTrail: String
        get() = prefs.getString("timelineCustomTrail", "dots") ?: "dots"
        set(value) { prefs.edit().putString("timelineCustomTrail", value).apply() }

    /** Optional mix-and-match accent color override ("auto", "green", "cyan", "amber", "pink", etc.). */
    var accentOverrideId: String
        get() = prefs.getString("accentOverrideId", "auto") ?: "auto"
        set(value) { prefs.edit().putString("accentOverrideId", value).apply() }

    /** Pure black #000000 background for OLED displays. */
    var oledBlack: Boolean
        get() = prefs.getBoolean("oledBlack", false)
        set(value) { prefs.edit().putBoolean("oledBlack", value).apply() }

    /** Corner geometry: "auto" (design default), "sharp" (2dp), "rounded" (10dp), or "pill" (16dp). */
    var cornerStyle: String
        get() = prefs.getString("cornerStyle", "auto") ?: "auto"
        set(value) { prefs.edit().putString("cornerStyle", value).apply() }

    /** Button fill style: "tinted", "outline", or "neon". */
    var buttonStyle: String
        get() = prefs.getString("buttonStyle", "tinted") ?: "tinted"
        set(value) { prefs.edit().putString("buttonStyle", value).apply() }

    /** Compact spacing mode for fitting more controls on screen. */
    var compactMode: Boolean
        get() = prefs.getBoolean("compactMode", false)
        set(value) { prefs.edit().putBoolean("compactMode", value).apply() }

    /** Stream Deck columns override: 0 = Auto (2 portrait / 4 landscape), or 2, 3, 4. */
    var deckColumns: Int
        get() = prefs.getInt("deckColumns", 0)
        set(value) { prefs.edit().putInt("deckColumns", value).apply() }

    /** Custom subtitle/callsign shown under the AUDIO HUB header (empty = default). */
    var customCallsign: String
        get() = prefs.getString("customCallsign", "") ?: ""
        set(value) { prefs.edit().putString("customCallsign", value.trim()).apply() }

    /** Tab & button animation style: "slide", "fade", "pop", "off". */
    var animationStyle: String
        get() = prefs.getString("animationStyle", "slide") ?: "slide"
        set(value) { prefs.edit().putString("animationStyle", value).apply() }

    val paired: Boolean get() = key != null

    /** Forgets the pairing (the PC refused this phone, or it was forgotten on the PC). */
    fun clearKey() {
        key = null
    }
}
