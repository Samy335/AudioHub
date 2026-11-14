package com.audiohub.phone

import android.content.Context
import android.net.ConnectivityManager
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.SocketTimeoutException

/**
 * Finds Audio Hub on the local network. Sends a UDP broadcast ("BAH-DISCOVER1" to port 5531);
 * every PC that is receiving answers us directly with "BAH-HERE1|name|audioPort".
 */
object PcFinder {
    private const val DISCOVERY_PORT = 5531
    private const val REQUEST = "BAH-DISCOVER1"
    private const val REPLY_TAG = "BAH-HERE1"

    data class Pc(val name: String, val address: String)

    /**
     * Chooses the PC to use after a scan: the one with the name we used before, or the only one found.
     * Returns null if it is not clear which one is meant.
     */
    fun pick(pcs: List<Pc>, savedName: String): Pc? =
        pcs.firstOrNull { savedName.isNotEmpty() && it.name == savedName } ?: pcs.singleOrNull()

    /** Blocks for about [timeoutMs]; call from a background thread. */
    fun scan(context: Context, timeoutMs: Int = 1800): List<Pc> {
        val found = LinkedHashMap<String, Pc>()
        val request = REQUEST.toByteArray(Charsets.US_ASCII)
        val targets = broadcastTargets(context)
        val buffer = ByteArray(256)

        DatagramSocket().use { socket ->
            socket.broadcast = true
            socket.soTimeout = 250

            val end = System.currentTimeMillis() + timeoutMs
            var nextSend = 0L

            while (System.currentTimeMillis() < end) {
                val now = System.currentTimeMillis()
                if (now >= nextSend) {
                    // UDP can drop packets, so ask a few times during the scan.
                    for (target in targets) {
                        try {
                            socket.send(DatagramPacket(request, request.size, target, DISCOVERY_PORT))
                        } catch (_: IOException) {
                        }
                    }
                    nextSend = now + 500
                }

                try {
                    val packet = DatagramPacket(buffer, buffer.size)
                    socket.receive(packet)

                    val parts = String(packet.data, 0, packet.length, Charsets.UTF_8).split('|')
                    val address = packet.address.hostAddress
                    if (parts.size >= 3 && parts[0] == REPLY_TAG && address != null) {
                        // The address comes from the reply itself, so it is the one this phone can reach.
                        found[address] = Pc(name = parts[1], address = address)
                    }
                } catch (_: SocketTimeoutException) {
                    // nothing yet, keep waiting
                }
            }
        }
        return found.values.toList()
    }

    /** The general broadcast address plus the broadcast address of the Wi-Fi network we are on. */
    private fun broadcastTargets(context: Context): List<InetAddress> {
        val targets = mutableListOf(InetAddress.getByName("255.255.255.255"))
        try {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val properties = manager.getLinkProperties(manager.activeNetwork)
            properties?.linkAddresses?.forEach { link ->
                val address = link.address
                if (address is Inet4Address) {
                    val bytes = address.address
                    val ip = ((bytes[0].toInt() and 0xFF) shl 24) or
                        ((bytes[1].toInt() and 0xFF) shl 16) or
                        ((bytes[2].toInt() and 0xFF) shl 8) or
                        (bytes[3].toInt() and 0xFF)
                    val prefix = link.prefixLength
                    val mask = if (prefix <= 0) 0 else -1 shl (32 - prefix)
                    val broadcast = ip or mask.inv()
                    targets.add(
                        InetAddress.getByAddress(
                            byteArrayOf(
                                (broadcast ushr 24).toByte(),
                                (broadcast ushr 16).toByte(),
                                (broadcast ushr 8).toByte(),
                                broadcast.toByte()
                            )
                        )
                    )
                }
            }
        } catch (_: Exception) {
            // The general broadcast is still tried.
        }
        return targets
    }
}
