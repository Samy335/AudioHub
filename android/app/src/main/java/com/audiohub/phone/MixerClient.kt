package com.audiohub.phone

import android.content.Context
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Base64
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors

/**
 * Connects to the PC's volume mixer (TCP port 5532) and keeps [MixerState] up to date.
 * Reconnects by itself; after several failed attempts it searches the network for the PC again
 * (so a changed PC address is fixed without you doing anything).
 *
 * Messages are one JSON object per line. See ControlServer.cs on the PC for the format.
 */
class MixerClient(
    private val context: Context,
    private val store: PcStore,
    private val getHost: () -> String,
    private val getSavedName: () -> String,
    private val onHostFound: (PcFinder.Pc) -> Unit
) {
    private companion object {
        const val PORT = 5532
        @Volatile var activeClient: MixerClient? = null
    }

    @Volatile private var running = false
    @Volatile private var socket: Socket? = null
    @Volatile private var activeTab = 0 // 0=audio, 1=mixer, 2=media, 3=power, 4=settings
    private var thread: Thread? = null
    private val writer = Executors.newSingleThreadExecutor()

    private fun isOwner(): Boolean = activeClient === this

    fun start() {
        if (running) return
        activeClient = this
        running = true
        thread = Thread({ loop() }, "mixer").also { it.start() }
    }

    fun stop() {
        running = false
        try { socket?.close() } catch (_: IOException) { }
        thread?.interrupt()
        writer.shutdown()
        if (isOwner()) {
            activeClient = null
            MixerState.connected = false
            MixerState.status = "IDLE"
        }
    }

    /** Drops the current connection so the loop connects again (used when the address changed). */
    fun reconnect() {
        try { socket?.close() } catch (_: IOException) { }
    }

    fun setVolume(id: String, value: Float) {
        send(JSONObject().put("cmd", "volume").put("id", id).put("value", value.toDouble()))
    }

    fun setMute(id: String, mute: Boolean) {
        send(JSONObject().put("cmd", "mute").put("id", id).put("value", mute))
    }

    fun sendMedia(action: String, sessionId: String = "") {
        val json = JSONObject().put("cmd", "media").put("action", action)
        if (sessionId.isNotEmpty()) json.put("id", sessionId)
        send(json)
    }

    fun sendMediaSeek(sessionId: String, posMs: Long) {
        val json = JSONObject()
            .put("cmd", "media")
            .put("action", "seek")
            .put("posMs", posMs.coerceAtLeast(0L))
        if (sessionId.isNotEmpty()) json.put("id", sessionId)
        send(json)
    }

    fun sendPower(action: String) {
        send(JSONObject().put("cmd", "power").put("action", action))
    }

    fun runDeck(id: String) {
        send(JSONObject().put("cmd", "deck_run").put("id", id))
    }

    fun addDeck(label: String, type: String, value: String, color: String, category: String) {
        send(
            JSONObject()
                .put("cmd", "deck_add")
                .put("label", label)
                .put("type", type)
                .put("value", value)
                .put("color", color)
                .put("category", category)
        )
    }

    fun deleteDeck(id: String) {
        send(JSONObject().put("cmd", "deck_delete").put("id", id))
    }

    fun sendDiscord(action: String) {
        send(JSONObject().put("cmd", "discord").put("action", action))
    }

    fun sendDiscordHotkeys(mute: String, deafen: String, stream: String) {
        send(
            JSONObject()
                .put("cmd", "discord")
                .put("action", "set_hotkeys")
                .put("mute", mute.trim().uppercase())
                .put("deafen", deafen.trim().uppercase())
                .put("stream", stream.trim().uppercase())
        )
    }

    fun sendWindowKey(sessionId: String, app: String, appId: String, mixerId: String, title: String, key: String) {
        send(
            JSONObject()
                .put("cmd", "win_input")
                .put("action", "key")
                .put("id", sessionId)
                .put("app", app)
                .put("appId", appId)
                .put("mixerId", mixerId)
                .put("title", title)
                .put("key", key)
        )
    }

    fun sendWindowText(sessionId: String, app: String, appId: String, mixerId: String, title: String, text: String) {
        send(
            JSONObject()
                .put("cmd", "win_input")
                .put("action", "text")
                .put("id", sessionId)
                .put("app", app)
                .put("appId", appId)
                .put("mixerId", mixerId)
                .put("title", title)
                .put("text", text)
        )
    }

    fun sendWindowTouch(
        action: String,
        nx: Float,
        ny: Float,
        mode: String,
        sessionId: String,
        app: String,
        appId: String,
        mixerId: String,
        title: String,
        button: String = "left",
        delta: Int = 0
    ) {
        send(
            JSONObject()
                .put("cmd", "win_input")
                .put("action", action)
                .put("nx", nx.toDouble())
                .put("ny", ny.toDouble())
                .put("mode", mode)
                .put("id", sessionId)
                .put("app", app)
                .put("appId", appId)
                .put("mixerId", mixerId)
                .put("title", title)
                .put("button", button)
                .put("delta", delta)
        )
    }

    fun sendTouchpadMove(dx: Int, dy: Int) {
        if (dx == 0 && dy == 0) return
        send(
            JSONObject()
                .put("cmd", "win_input")
                .put("action", "mouse_move")
                .put("dx", dx)
                .put("dy", dy)
        )
    }

    fun sendTouchpadClick(button: String) {
        send(
            JSONObject()
                .put("cmd", "win_input")
                .put("action", "mouse_click")
                .put("button", button)
        )
    }

    fun sendTouchpadScroll(delta: Int) {
        if (delta == 0) return
        send(
            JSONObject()
                .put("cmd", "win_input")
                .put("action", "mouse_scroll")
                .put("delta", delta)
        )
    }

    fun setActiveTab(tab: Int) {
        activeTab = tab
        sendConfig()
    }

    /** Sends tab-aware visualizer / battery-saver config to Windows ControlServer. */
    fun sendConfig() {
        val wantApps = activeTab == 1 || activeTab == 2   // MIXER or MEDIA
        val wantMini = RetroTheme.getDesign(store.designId).showMiniPlayer
        val wantMedia = activeTab == 2 || wantMini        // MEDIA tab or active Sticky Mini-Player
        val wantDeck = activeTab == 5                     // DECK only
        val wantDiscord = activeTab == 6                  // DISCORD only
        val meters = wantApps && store.visualizers
        val lowPower = store.lowPowerMode
        val intervalMs = when {
            wantDiscord -> if (lowPower) 1500 else 600
            !wantApps && activeTab != 2 -> 2000           // AUDIO / POWER / SETTINGS / DECK: light sync
            lowPower -> 1500
            !meters -> 1000
            else -> 250
        }
        send(
            JSONObject()
                .put("cmd", "config")
                .put("apps", wantApps)
                .put("media", wantMedia)
                .put("deck", wantDeck)
                .put("discord", wantDiscord)
                .put("meters", meters)
                .put("sendArt", activeTab == 2 && !lowPower)
                .put("intervalMs", intervalMs)
        )
    }

    private fun send(json: JSONObject) {
        val line = (json.toString() + "\n").toByteArray(Charsets.UTF_8)
        try {
            writer.execute {
                try {
                    socket?.getOutputStream()?.let {
                        it.write(line)
                        it.flush()
                    }
                } catch (_: Exception) {
                    // The connection is gone; the loop will reconnect.
                }
            }
        } catch (_: Exception) {
            // Stopped already.
        }
    }

    private fun loop() {
        var failures = 0
        var lastEmptyScanAt = 0L
        while (running) {
            val host = getHost().trim()
            if (host.isEmpty()) {
                val now = SystemClock.uptimeMillis()
                if (now - lastEmptyScanAt >= 2500L) {
                    lastEmptyScanAt = now
                    if (isOwner()) MixerState.status = "SEARCHING FOR PC..."
                    if (rediscover()) continue
                }
                if (isOwner()) MixerState.status = "NO PC"
                if (!pause(800)) break
                continue
            }

            if (!store.paired) {
                if (isOwner()) MixerState.status = "NOT PAIRED"
                if (!pause(1000)) break
                continue
            }

            if (isOwner()) MixerState.status = "CONNECTING..."
            try {
                val sock = Socket()
                sock.tcpNoDelay = true
                sock.keepAlive = true
                sock.connect(InetSocketAddress(host, PORT), 1500)
                sock.soTimeout = 5000 // the PC sends several updates per second; silence means the link died
                socket = sock
                failures = 0

                PcAuth.authenticate(sock, store)
                sock.soTimeout = 8000
                sendConfig()

                if (isOwner()) {
                    MixerState.connected = true
                    MixerState.status = "LIVE"
                }

                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                while (running) {
                    val line = reader.readLine() ?: break
                    handle(line)
                }
            } catch (e: PcAuth.Refused) {
                store.clearKey() // the PC forgot this phone: wait for a new pairing
            } catch (e: Exception) {
                if (running) failures++
            } finally {
                if (isOwner()) MixerState.connected = false
                try { socket?.close() } catch (_: IOException) { }
                socket = null
            }

            if (!running) break
            if (!store.paired) continue
            if (isOwner()) MixerState.status = "LINK LOST - RETRYING"

            // Immediately scan on the very first failure so a changed PC IP or delayed Wi-Fi wakeup
            // reconnects right away instead of waiting 12+ seconds like before.
            if (failures >= 1) {
                if (isOwner()) MixerState.status = "SEARCHING FOR PC..."
                if (rediscover()) {
                    failures = 0
                    continue
                }
            }
            if (!pause(1000)) break
        }
        if (isOwner()) MixerState.connected = false
    }

    private fun rediscover(): Boolean {
        val pcs = try {
            PcFinder.scan(context, timeoutMs = 1500, preferredName = getSavedName(), earlyStop = true)
        } catch (_: Exception) {
            emptyList()
        }
        val pick = PcFinder.pick(pcs, getSavedName()) ?: return false
        val previous = getHost().trim()
        if (pick.address != previous || getSavedName().isEmpty()) {
            store.host = pick.address
            store.name = pick.name
            onHostFound(pick)
        }
        return true
    }

    private fun pause(ms: Long): Boolean =
        try {
            Thread.sleep(ms)
            true
        } catch (_: InterruptedException) {
            false
        }

    private fun handle(line: String) {
        if (!isOwner()) return
        try {
            val obj = JSONObject(line)
            if (obj.optString("type") != "state") return
            MixerState.connected = true
            MixerState.status = "LIVE"

            val m = obj.optJSONObject("master")
            if (m != null) {
                MixerState.master = MixerApp(
                    "master", "MAIN VOLUME",
                    m.optDouble("volume", 0.0).toFloat(),
                    m.optBoolean("mute", false),
                    m.optDouble("peak", 0.0).toFloat(),
                    true
                )
            }

            val array = obj.optJSONArray("apps")
            if (array != null) {
                val list = ArrayList<MixerApp>(array.length())
                for (i in 0 until array.length()) {
                    val a = array.getJSONObject(i)
                    list.add(
                        MixerApp(
                            a.getString("id"),
                            a.optString("name", a.getString("id")),
                            a.optDouble("volume", 0.0).toFloat(),
                            a.optBoolean("mute", false),
                            a.optDouble("peak", 0.0).toFloat(),
                            a.optBoolean("active", false)
                        )
                    )
                }
                MixerState.apps = list
            }
            if (obj.has("device")) MixerState.device = obj.optString("device", "")
            MixerState.powerAllowed = obj.optBoolean("powerAllowed", true)

            val sessionsArr = obj.optJSONArray("mediaSessions")
            if (sessionsArr != null) {
                val prevById = MixerState.mediaSessions.associateBy { it.id }
                val parsed = ArrayList<MediaInfo>(sessionsArr.length())
                for (i in 0 until sessionsArr.length()) {
                    val med = sessionsArr.getJSONObject(i)
                    val id = med.optString("id", "session-$i")
                    val artHash = med.optString("artHash", "")
                    val artB64 = if (med.isNull("art")) "" else med.optString("art", "")
                    val prev = prevById[id]
                    val bitmap = when {
                        artHash.isEmpty() -> null
                        artB64.isNotEmpty() -> try {
                            val bytes = Base64.decode(artB64, Base64.DEFAULT)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        } catch (_: Exception) {
                            prev?.art
                        }
                        prev != null && artHash == prev.artHash -> prev.art
                        else -> null
                    }
                    parsed.add(
                        MediaInfo(
                            id = id,
                            appId = med.optString("appId", ""),
                            app = med.optString("app", ""),
                            emblem = med.optString("emblem", "none"),
                            mixerId = med.optString("mixerId", ""),
                            title = med.optString("title", ""),
                            artist = med.optString("artist", ""),
                            playing = med.optBoolean("playing", false),
                            posMs = med.optLong("posMs", 0L),
                            durMs = med.optLong("durMs", 0L),
                            canSeek = med.optBoolean("canSeek", false),
                            receivedAtMs = SystemClock.uptimeMillis(),
                            artHash = artHash,
                            art = bitmap
                        )
                    )
                }
                MixerState.mediaSessions = parsed
            }

            val deckArr = obj.optJSONArray("deckButtons")
            if (deckArr != null) {
                val prevById = MixerState.deckButtons.associateBy { it.id }
                val deckList = ArrayList<DeckButtonInfo>(deckArr.length())
                for (i in 0 until deckArr.length()) {
                    val b = deckArr.getJSONObject(i)
                    val id = b.optString("id", "")
                    val iconB64 = if (b.isNull("icon")) "" else b.optString("icon", "")
                    val iconBmp = if (iconB64.isNotEmpty()) {
                        try {
                            val bytes = Base64.decode(iconB64, Base64.DEFAULT)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        } catch (_: Exception) {
                            prevById[id]?.icon
                        }
                    } else {
                        prevById[id]?.icon
                    }
                    deckList.add(
                        DeckButtonInfo(
                            id = id,
                            label = b.optString("label", "SHORTCUT"),
                            type = b.optString("type", "hotkey"),
                            value = b.optString("value", ""),
                            color = b.optString("color", "green"),
                            category = b.optString("category", "Custom"),
                            icon = iconBmp
                        )
                    )
                }
                MixerState.deckButtons = deckList
            }

            val pcAppsArr = obj.optJSONArray("pcApps")
            if (pcAppsArr != null) {
                val appsList = ArrayList<PcAppInfo>(pcAppsArr.length())
                for (i in 0 until pcAppsArr.length()) {
                    val a = pcAppsArr.getJSONObject(i)
                    appsList.add(PcAppInfo(a.optString("name", ""), a.optString("path", "")))
                }
                MixerState.pcApps = appsList
            }

            val discObj = obj.optJSONObject("discord")
            if (discObj != null) {
                val membersArr = discObj.optJSONArray("members")
                val membersList = ArrayList<DiscordMemberInfo>()
                if (membersArr != null) {
                    for (i in 0 until membersArr.length()) {
                        val m = membersArr.getJSONObject(i)
                        membersList.add(
                            DiscordMemberInfo(
                                id = m.optString("id", ""),
                                name = m.optString("name", "User"),
                                mute = m.optBoolean("mute", false),
                                deaf = m.optBoolean("deaf", false)
                            )
                        )
                    }
                }
                MixerState.discord = DiscordInfo(
                    rpcConnected = discObj.optBoolean("rpcConnected", false),
                    status = discObj.optString("status", "HOTKEY MODE"),
                    muted = discObj.optBoolean("muted", false),
                    deafened = discObj.optBoolean("deafened", false),
                    channel = discObj.optString("channel", ""),
                    lastEvent = discObj.optString("lastEvent", ""),
                    muteHotkey = discObj.optString("muteHotkey", "CTRL+SHIFT+M").ifBlank { "CTRL+SHIFT+M" },
                    deafenHotkey = discObj.optString("deafenHotkey", "CTRL+SHIFT+D").ifBlank { "CTRL+SHIFT+D" },
                    streamHotkey = discObj.optString("streamHotkey", "CTRL+SHIFT+S").ifBlank { "CTRL+SHIFT+S" },
                    members = membersList
                )
            }
        } catch (_: Exception) {
            // Ignore a damaged line; the next update replaces it.
        }
    }
}
