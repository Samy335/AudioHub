package com.audiohub.phone

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Authenticated AES-256-GCM framing matching Services/StreamCrypto.cs on Windows.
 * Wire format per frame: [uint32_LE plaintextLen][ciphertext (plaintextLen bytes)][tag (16 bytes)].
 * Nonce (12 bytes): [direction (1=phone->pc, 2=pc->phone), 0, 0, 0, uint64_LE counter].
 * AAD: the 12-byte stream header.
 */
class StreamCrypto(
    sessionKey: ByteArray,
    private val direction: Byte,
    headerAad: ByteArray
) {
    companion object {
        const val TAG_BITS = 128
        const val TAG_BYTES = 16
        const val MAX_FRAME_BYTES = 256 * 1024
    }

    private val keySpec = SecretKeySpec(sessionKey, "AES")
    private val aad = headerAad.copyOf()
    private val nonce = ByteArray(12)
    private val lenBuf = ByteArray(4)
    private var counter = 0L

    private fun nextNonce(): ByteArray {
        nonce[0] = direction
        nonce[1] = 0
        nonce[2] = 0
        nonce[3] = 0
        var c = counter++
        for (i in 0 until 8) {
            nonce[4 + i] = (c and 0xFFL).toByte()
            c = c ushr 8
        }
        return nonce
    }

    fun writeEncryptedFrame(out: OutputStream, plaintext: ByteArray, offset: Int, length: Int) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(TAG_BITS, nextNonce()))
        cipher.updateAAD(aad)
        val encryptedAndTag = cipher.doFinal(plaintext, offset, length)

        ByteBuffer.wrap(lenBuf).order(ByteOrder.LITTLE_ENDIAN).putInt(length)
        out.write(lenBuf)
        out.write(encryptedAndTag)
    }

    /** Reads and decrypts one frame, or returns null on clean EOF. */
    fun readDecryptedFrame(input: InputStream): ByteArray? {
        if (!readExact(input, lenBuf, 4)) return null
        val len = ByteBuffer.wrap(lenBuf).order(ByteOrder.LITTLE_ENDIAN).int
        if (len <= 0 || len > MAX_FRAME_BYTES) {
            throw IOException("Invalid encrypted frame length ($len)")
        }

        val cipherAndTag = ByteArray(len + TAG_BYTES)
        if (!readExact(input, cipherAndTag, cipherAndTag.size)) return null

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(TAG_BITS, nextNonce()))
        cipher.updateAAD(aad)
        return cipher.doFinal(cipherAndTag)
    }

    private fun readExact(input: InputStream, buf: ByteArray, count: Int): Boolean {
        var offset = 0
        while (offset < count) {
            val n = input.read(buf, offset, count - offset)
            if (n < 0) return false
            offset += n
        }
        return true
    }
}

/**
 * Ultra-fast, zero-allocation streaming AES-128-CTR cipher matching Services/StreamCrypto.cs (AesCtrCipher).
 * Initialized ONCE per TCP connection and uses hardware ARMv8 AES via Conscrypt with zero framing overhead.
 */
class AesCtrCipher(sessionKey: ByteArray, direction: Byte, encrypt: Boolean) {
    private val cipher: Cipher = Cipher.getInstance("AES/CTR/NoPadding").apply {
        val key = SecretKeySpec(sessionKey.copyOfRange(0, 16), "AES")
        val iv = sessionKey.copyOfRange(16, 32)
        iv[0] = (iv[0].toInt() xor direction.toInt()).toByte()
        init(if (encrypt) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE, key, IvParameterSpec(iv))
    }

    /** Transforms [length] bytes from [input] into [output] with zero heap allocations. */
    fun transform(input: ByteArray, offset: Int, length: Int, output: ByteArray): Int =
        cipher.update(input, offset, length, output, 0)
}
