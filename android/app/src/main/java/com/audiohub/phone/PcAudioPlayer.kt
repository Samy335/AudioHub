package com.audiohub.phone

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max

/**
 * Receives AES-256-GCM encrypted PC loopback audio ("BAP2") over TCP port 5530 and plays it
 * on the phone through [AudioTrack] ("Wireless Headphones" mode).
 */
class PcAudioPlayer(
    host: String,
    private val port: Int,
    private val store: PcStore,
    private val onStatus: (String) -> Unit,
    private val onLevel: (Float) -> Unit,
    private val onFinished: (PcAudioPlayer) -> Unit,
    private val rediscover: () -> String? = { null }
) {
    @Volatile private var currentHost = host
    @Volatile private var running = false
    @Volatile private var socket: Socket? = null
    @Volatile private var track: AudioTrack? = null
    private var thread: Thread? = null

    fun start() {
        running = true
        thread = Thread({ runLoop() }, "pc-audio").also { it.start() }
    }

    fun stop() {
        running = false
        try { socket?.close() } catch (_: IOException) { }
        try { track?.stop() } catch (_: Exception) { }
        thread?.interrupt()
    }

    private fun runLoop() {
        var failures = 0
        try {
            while (running) {
                onStatus("CONNECTING...")
                var sock: Socket? = null
                var audioTrack: AudioTrack? = null
                try {
                    sock = Socket()
                    sock.tcpNoDelay = true
                    sock.keepAlive = true
                    sock.connect(InetSocketAddress(currentHost, port), 3000)
                    socket = sock
                    failures = 0

                    sock.soTimeout = 8000
                    val sessionKey = PcAuth.authenticate(sock, store)

                    // Request AES-256-GCM encrypted PC loopback stream.
                    val out = sock.getOutputStream()
                    out.write("BAP2".toByteArray(Charsets.US_ASCII))
                    out.flush()

                    // Read 12-byte format header from PC: [BAP2(4)][rate(4)][channels(2)][bits(2)]
                    val input = sock.getInputStream()
                    val header = readExact(input, 12)
                    val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                    val magic = String(header, 0, 4, Charsets.US_ASCII)
                    bb.position(4)
                    val sampleRate = bb.int
                    val channels = bb.short.toInt()
                    val bits = bb.short.toInt()

                    if (magic != "BAP2" || bits != 16 || channels !in 1..2 || sampleRate !in 8000..192000) {
                        throw IOException("Unsupported PC audio format ($magic $sampleRate Hz $channels ch)")
                    }

                    // Silence on PC means loopback sends nothing; disable read timeout and rely on TCP keepalive.
                    sock.soTimeout = 0

                    audioTrack = buildTrack(sampleRate, channels)
                    track = audioTrack
                    audioTrack.play()

                    val crypto = StreamCrypto(sessionKey, 2, header)
                    onStatus("LIVE <- $currentHost [AES-256]")

                    while (running) {
                        val pcm = crypto.readDecryptedFrame(input) ?: break
                        if (pcm.isNotEmpty()) {
                            audioTrack.write(pcm, 0, pcm.size)
                            onLevel(peakOf(pcm, pcm.size))
                        }
                    }
                } catch (e: PcAuth.Refused) {
                    store.clearKey()
                    onStatus("NOT PAIRED - ENTER THE PC CODE")
                    running = false
                } catch (e: Exception) {
                    if (running) {
                        onStatus("LINK LOST - RETRYING")
                        failures++
                    }
                } finally {
                    try { audioTrack?.stop() } catch (_: Exception) { }
                    try { audioTrack?.release() } catch (_: Exception) { }
                    track = null
                    try { sock?.close() } catch (_: IOException) { }
                    socket = null
                    onLevel(0f)
                }

                if (running) {
                    if (failures >= 3) {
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
            onLevel(0f)
            if (store.paired) onStatus("IDLE")
            onFinished(this)
        }
    }

    private fun buildTrack(sampleRate: Int, channels: Int): AudioTrack {
        val channelMask = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        val minBuf = AudioTrack.getMinBufferSize(sampleRate, channelMask, AudioFormat.ENCODING_PCM_16BIT)
        val wanted = sampleRate / 50 * channels * 2 * 4 // ~80 ms buffer
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(channelMask)
            .build()

        val builder = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(minBuf, wanted))
            .setTransferMode(AudioTrack.MODE_STREAM)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        }
        return builder.build()
    }

    private fun readExact(input: InputStream, count: Int): ByteArray {
        val buf = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val n = input.read(buf, offset, count - offset)
            if (n < 0) throw IOException("connection closed")
            offset += n
        }
        return buf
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
