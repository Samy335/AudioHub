package com.audiohub.phone

import android.os.Build
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Pairing with the PC. Every connection to the PC starts with this handshake (see DeviceAuth.cs).
 *
 * PC sends a 16-byte nonce. Then the phone sends one of:
 *   known phone: 0x01, deviceId(16), HMAC-SHA256(key, "BAH-AUTH" + nonce + deviceId)
 *   pairing:     0x02, deviceId(16), nameLen(1), name, phoneNonce(16),
 *                HMAC-SHA256(code, "BAH-PAIR" + nonce + phoneNonce + deviceId)
 * The PC answers 0x01 + nameLen + name (accepted), 0x00 (refused) or 0x02 (no valid code on the PC).
 * After pairing both sides derive the key HMAC-SHA256(code, "BAH-KEY" + nonce + phoneNonce + deviceId).
 */
object PcAuth {
    const val CONTROL_PORT = 5532

    /** The PC does not know this phone (or its key is wrong): the phone has to be paired again. */
    class Refused : IOException("not paired")

    sealed class PairResult {
        data class Ok(val pcName: String) : PairResult()
        object WrongCode : PairResult()
        object NoCode : PairResult()
        data class Failed(val reason: String) : PairResult()
    }

    private val random = SecureRandom()

    /** The name the PC shows for this phone, at most 40 bytes. */
    fun deviceName(): String {
        val maker = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        val full = if (model.startsWith(maker, ignoreCase = true) || maker.isEmpty()) model else "$maker $model"
        var name = full.ifEmpty { "Android phone" }
        while (name.toByteArray(Charsets.UTF_8).size > 40) name = name.dropLast(1)
        return name
    }

    /**
     * Runs the handshake for a phone that is already paired and returns the derived 32-byte
     * per-session encryption key. Throws [Refused] if the PC says no.
     */
    fun authenticate(socket: Socket, store: PcStore): ByteArray {
        val key = store.key ?: throw Refused()
        val input = socket.getInputStream()
        val output = socket.getOutputStream()

        val nonce = readExact(input, 16)
        val id = store.deviceId
        val mac = hmac(key, "BAH-AUTH".toByteArray(Charsets.US_ASCII) + nonce + id)

        output.write(byteArrayOf(1) + id + mac)
        output.flush()

        val status = input.read()
        if (status != 1) throw Refused()
        skipName(input)
        return hmac(key, "BAH-ENC".toByteArray(Charsets.US_ASCII) + nonce + id)
    }

    /** Pairs with the PC using the 6-digit code shown on it. Blocking: call from a background thread. */
    fun pair(host: String, code: String, store: PcStore): PairResult {
        val digits = code.filter { it.isDigit() }
        if (digits.length != 6) return PairResult.Failed("ENTER THE 6-DIGIT CODE")

        return try {
            Socket().use { socket ->
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(host, CONTROL_PORT), 3000)
                socket.soTimeout = 8000

                val input = socket.getInputStream()
                val output = socket.getOutputStream()

                val serverNonce = readExact(input, 16)
                val phoneNonce = ByteArray(16).also { random.nextBytes(it) }
                val id = store.deviceId
                val name = deviceName().toByteArray(Charsets.UTF_8)
                val codeBytes = digits.toByteArray(Charsets.US_ASCII)

                val mac = hmac(codeBytes, "BAH-PAIR".toByteArray(Charsets.US_ASCII) + serverNonce + phoneNonce + id)
                output.write(byteArrayOf(2) + id + byteArrayOf(name.size.toByte()) + name + phoneNonce + mac)
                output.flush()

                when (input.read()) {
                    1 -> {
                        val pcName = readName(input)
                        val key = hmac(codeBytes, "BAH-KEY".toByteArray(Charsets.US_ASCII) + serverNonce + phoneNonce + id)
                        store.key = key
                        PairResult.Ok(pcName)
                    }
                    2 -> PairResult.NoCode
                    0 -> PairResult.WrongCode
                    else -> PairResult.Failed("PC CLOSED THE CONNECTION")
                }
            }
        } catch (e: Exception) {
            PairResult.Failed("CANNOT REACH THE PC")
        }
    }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    private fun readExact(input: InputStream, count: Int): ByteArray {
        val buffer = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val n = input.read(buffer, offset, count - offset)
            if (n < 0) throw IOException("connection closed")
            offset += n
        }
        return buffer
    }

    private fun readName(input: InputStream): String {
        val length = input.read()
        if (length < 0) throw IOException("connection closed")
        return String(readExact(input, length), Charsets.UTF_8)
    }

    private fun skipName(input: InputStream) {
        readName(input)
    }
}
