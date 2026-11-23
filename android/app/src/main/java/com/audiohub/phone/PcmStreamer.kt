package com.audiohub.phone

import android.media.AudioRecord
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max

/**
 * Captures 16-bit PCM from an [AudioRecord] and sends it to the PC over TCP.
 * Reconnects automatically if the link drops, until [stop] is called. If the PC cannot be reached
 * several times in a row (for example its address changed), [rediscover] is asked for a new address.
 *
 * Wire format (little-endian): 4-byte magic ("BAH1" phone audio, "BAM1" microphone),
 * int32 sample rate, int16 channels, int16 bits per sample, then raw PCM.
 */
class PcmStreamer(
    host: String,
    private val port: Int,
    private val store: PcStore,
    private val magic: String,
    private val sampleRate: Int,
    private val channels: Int,
    private val createRecord: () -> AudioRecord,
    private val onStatus: (String) -> Unit,
    private val onLevel: (Float) -> Unit,
    private val onFinished: (PcmStreamer) -> Unit,
    private val rediscover: () -> String? = { null }
) {
    @Volatile private var currentHost = host
    @Volatile private var running = false
    @Volatile private var socket: Socket? = null
    @Volatile private var record: AudioRecord? = null
    private var thread: Thread? = null

    fun start() {
        running = true
        thread = Thread({ runLoop() }, "pcm-$magic").also { it.start() }
    }

    fun stop() {
        running = false
        try { socket?.close() } catch (_: IOException) { }
        try { record?.stop() } catch (_: IllegalStateException) { }
        thread?.interrupt()
    }

    private fun header(): ByteArray {
        val buffer = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put(magic.toByteArray(Charsets.US_ASCII))
        buffer.putInt(sampleRate)
        buffer.putShort(channels.toShort())
        buffer.putShort(16.toShort())
        return buffer.array()
    }

    private fun runLoop() {
        val rec = try {
            createRecord()
        } catch (e: Exception) {
            onStatus("CAPTURE ERROR: ${e.message}")
            onFinished(this)
            return
        }
        record = rec

        // 20 ms of audio per packet keeps the delay low.
        val chunk = ByteArray(sampleRate / 50 * channels * 2)
        var failures = 0

        try {
            while (running) {
                onStatus("CONNECTING...")
                var sock: Socket? = null
                try {
                    sock = Socket()
                    sock.tcpNoDelay = true
                    sock.keepAlive = true
                    sock.connect(InetSocketAddress(currentHost, port), 3000)
                    socket = sock
                    failures = 0

                    // Only paired phones are let in; this also derives the per-session AES-256-GCM key.
                    sock.soTimeout = 8000
                    val sessionKey = PcAuth.authenticate(sock, store)
                    sock.soTimeout = 0

                    val hdr = header()
                    val encrypted = magic == "BAE1" || magic == "BAM2"
                    val crypto = if (encrypted) StreamCrypto(sessionKey, 1, hdr) else null

                    val out = sock.getOutputStream()
                    out.write(hdr)

                    rec.startRecording()
                    onStatus(if (encrypted) "LIVE -> $currentHost [AES-256]" else "LIVE -> $currentHost")

                    while (running) {
                        val n = rec.read(chunk, 0, chunk.size)
                        if (n < 0) {
                            if (running) onStatus("CAPTURE STOPPED")
                            running = false
                            break
                        }
                        if (n > 0) {
                            if (crypto != null) {
                                crypto.writeEncryptedFrame(out, chunk, 0, n)
                            } else {
                                out.write(chunk, 0, n)
                            }
                            onLevel(peakOf(chunk, n))
                        }
                    }
                } catch (e: PcAuth.Refused) {
                    // The PC does not know this phone any more: stop and ask for a new pairing.
                    store.clearKey()
                    onStatus("NOT PAIRED - ENTER THE PC CODE")
                    running = false
                } catch (e: Exception) {
                    if (running) {
                        onStatus("LINK LOST - RETRYING")
                        failures++
                    }
                } finally {
                    try { rec.stop() } catch (_: IllegalStateException) { }
                    try { sock?.close() } catch (_: IOException) { }
                    socket = null
                    onLevel(0f)
                }

                if (running) {
                    if (failures >= 3) {
                        // The PC may have a new address: look for it again.
                        failures = 0
                        onStatus("SEARCHING FOR PC...")
                        val found = try { rediscover() } catch (_: Exception) { null }
                        if (found != null) currentHost = found
                    }
                    try {
                        Thread.sleep(2000)
                    } catch (_: InterruptedException) {
                        break
                    }
                }
            }
        } finally {
            try { rec.release() } catch (_: Exception) { }
            record = null
            onLevel(0f)
            if (store.paired) onStatus("IDLE")
            onFinished(this)
        }
    }

    private fun peakOf(data: ByteArray, length: Int): Float {
        var peak = 0
        var i = 0
        while (i + 1 < length) {
            val sample = (data[i].toInt() and 0xFF) or (data[i + 1].toInt() shl 8)
            peak = max(peak, abs(sample))
            i += 2
        }
        return peak / 32768f
    }
}
