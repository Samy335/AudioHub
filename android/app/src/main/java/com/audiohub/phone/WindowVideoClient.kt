package com.audiohub.phone

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Streams live JPEG video frames of a specific Windows media window (or full PC monitor)
 * over the authenticated TCP port 5530 ("BAV1") channel.
 */
class WindowVideoClient(
    private val host: String,
    private val port: Int,
    private val store: PcStore,
    private val sessionId: String,
    private val app: String,
    private val appId: String,
    private val mixerId: String,
    private val title: String,
    private val mode: String,      // "window" or "screen"
    private val maxWidth: Int,     // 640 / 960 / 1280
    private val quality: Int,      // 58 / 68 / 78
    private val fps: Int,          // 24
    private val onFrame: (bitmap: Bitmap, w: Int, h: Int, fps: Int, isScreen: Boolean) -> Unit,
    private val onStatus: (String) -> Unit
) {
    @Volatile private var running = false
    @Volatile private var socket: Socket? = null
    private var thread: Thread? = null

    fun start() {
        if (running) return
        running = true
        thread = Thread({ runLoop() }, "window-video").also { it.start() }
    }

    fun stop() {
        running = false
        try { socket?.close() } catch (_: IOException) { }
        thread?.interrupt()
    }

    private fun runLoop() {
        val decodeOpts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        var frameBuf = ByteArray(128 * 1024)

        while (running) {
            onStatus("CONNECTING VIDEO...")
            var sock: Socket? = null
            try {
                sock = Socket()
                sock.tcpNoDelay = true
                sock.keepAlive = true
                sock.receiveBufferSize = 256 * 1024
                sock.connect(InetSocketAddress(host, port), 3000)
                socket = sock

                sock.soTimeout = 8000
                PcAuth.authenticate(sock, store)

                // Send "BAV1" + [uint16_LE jsonLen][UTF-8 JSON request]
                val reqJson = JSONObject()
                    .put("id", sessionId)
                    .put("app", app)
                    .put("appId", appId)
                    .put("mixerId", mixerId)
                    .put("title", title)
                    .put("mode", mode)
                    .put("maxWidth", maxWidth)
                    .put("quality", quality)
                    .put("fps", fps)
                    .toString()
                    .toByteArray(Charsets.UTF_8)

                val out = sock.getOutputStream()
                val intro = ByteBuffer.allocate(4 + 2 + reqJson.size).order(ByteOrder.LITTLE_ENDIAN)
                intro.put("BAV1".toByteArray(Charsets.US_ASCII))
                intro.putShort(reqJson.size.toShort())
                intro.put(reqJson)
                out.write(intro.array())
                out.flush()

                sock.soTimeout = 6000
                val input = sock.getInputStream()
                val hdr = ByteArray(9)
                val msgLenBuf = ByteArray(2)

                var framesInWindow = 0
                var lastFpsMark = SystemClock.uptimeMillis()
                var measuredFps = 0

                while (running) {
                    readExact(input, hdr, 9)
                    val bb = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN)
                    val jpegLen = bb.int
                    val w = bb.short.toInt() and 0xFFFF
                    val h = bb.short.toInt() and 0xFFFF
                    val flags = bb.get().toInt() and 0xFF

                    if (jpegLen == 0) {
                        // Server text status notification (e.g. window minimized / not found)
                        readExact(input, msgLenBuf, 2)
                        val mLen = ByteBuffer.wrap(msgLenBuf).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
                        if (mLen in 1..1024) {
                            val mb = ByteArray(mLen)
                            readExact(input, mb, mLen)
                            onStatus(String(mb, Charsets.UTF_8))
                        }
                        continue
                    }

                    if (jpegLen < 0 || jpegLen > 8 * 1024 * 1024) {
                        throw IOException("Invalid frame size: $jpegLen")
                    }

                    if (frameBuf.size < jpegLen) {
                        frameBuf = ByteArray(jpegLen + 32 * 1024)
                    }
                    readExact(input, frameBuf, jpegLen)

                    val bmp = BitmapFactory.decodeByteArray(frameBuf, 0, jpegLen, decodeOpts)
                    if (bmp != null) {
                        framesInWindow++
                        val now = SystemClock.uptimeMillis()
                        if (now - lastFpsMark >= 1000L) {
                            measuredFps = ((framesInWindow * 1000L) / (now - lastFpsMark).coerceAtLeast(1L)).toInt()
                            framesInWindow = 0
                            lastFpsMark = now
                        }
                        onFrame(bmp, w, h, measuredFps, (flags and 1) != 0)
                    }
                }
            } catch (e: PcAuth.Refused) {
                store.clearKey()
                onStatus("NOT PAIRED — RE-PAIR IN AUDIO TAB")
                running = false
            } catch (_: Exception) {
                if (running) onStatus("VIDEO LINK LOST — RETRYING...")
            } finally {
                try { sock?.close() } catch (_: IOException) { }
                socket = null
            }

            if (running) {
                try {
                    Thread.sleep(1200)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
    }

    private fun readExact(input: InputStream, buf: ByteArray, count: Int) {
        var off = 0
        while (off < count) {
            val n = input.read(buf, off, count - off)
            if (n < 0) throw IOException("stream closed")
            off += n
        }
    }
}
