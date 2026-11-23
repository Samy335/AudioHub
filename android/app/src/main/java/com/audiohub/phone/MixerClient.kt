package com.audiohub.phone

import android.content.Context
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
    }

    @Volatile private var running = false
    @Volatile private var socket: Socket? = null
    private var thread: Thread? = null
    private val writer = Executors.newSingleThreadExecutor()

    fun start() {
        if (running) return
        running = true
        thread = Thread({ loop() }, "mixer").also { it.start() }
    }

    fun stop() {
        running = false
        try { socket?.close() } catch (_: IOException) { }
        thread?.interrupt()
        writer.shutdown()
        MixerState.connected = false
        MixerState.status = "IDLE"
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
        while (running) {
            val host = getHost().trim()
            if (host.isEmpty()) {
                MixerState.status = "NO PC"
                if (!pause(1000)) break
                continue
            }

            if (!store.paired) {
                MixerState.status = "NOT PAIRED"
                if (!pause(1000)) break
                continue
            }

            MixerState.status = "CONNECTING..."
            try {
                val sock = Socket()
                sock.tcpNoDelay = true
                sock.keepAlive = true
                sock.connect(InetSocketAddress(host, PORT), 2500)
                sock.soTimeout = 5000 // the PC sends several updates per second; silence means the link died
                socket = sock
                failures = 0

                PcAuth.authenticate(sock, store)
                sock.soTimeout = 5000

                MixerState.connected = true
                MixerState.status = "LIVE"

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
                MixerState.connected = false
                try { socket?.close() } catch (_: IOException) { }
                socket = null
            }

            if (!running) break
            if (!store.paired) continue
            MixerState.status = "LINK LOST - RETRYING"

            if (failures >= 3) {
                failures = 0
                MixerState.status = "SEARCHING FOR PC..."
                rediscover()
            }
            if (!pause(1500)) break
        }
        MixerState.connected = false
    }

    private fun rediscover() {
        val pcs = try {
            PcFinder.scan(context)
        } catch (e: Exception) {
            emptyList()
        }
        val pick = PcFinder.pick(pcs, getSavedName()) ?: return
        if (pick.address != getHost().trim()) onHostFound(pick)
    }

    private fun pause(ms: Long): Boolean =
        try {
            Thread.sleep(ms)
            true
        } catch (_: InterruptedException) {
            false
        }

    private fun handle(line: String) {
        try {
            val obj = JSONObject(line)
            if (obj.optString("type") != "state") return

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

            val list = ArrayList<MixerApp>()
            val array = obj.optJSONArray("apps")
            if (array != null) {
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
            }
            MixerState.apps = list
            MixerState.device = obj.optString("device", "")
        } catch (_: Exception) {
            // Ignore a damaged line; the next update replaces it.
        }
    }
}
