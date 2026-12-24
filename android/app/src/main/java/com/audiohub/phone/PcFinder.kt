package com.audiohub.phone

import android.content.Context
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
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
        pcs.firstOrNull { savedName.isNotEmpty() && it.name.equals(savedName, ignoreCase = true) }
            ?: pcs.singleOrNull()

    /**
     * Blocks for up to [timeoutMs]; call from a background thread.
     * When [earlyStop] is true, returns immediately once [preferredName] answers (or 350ms after
     * the first reply when [preferredName] is empty) so auto-connect feels instant.
     */
    fun scan(
        context: Context,
        timeoutMs: Int = 1800,
        preferredName: String = "",
        earlyStop: Boolean = false
    ): List<Pc> {
        val found = LinkedHashMap<String, Pc>()
        val request = REQUEST.toByteArray(Charsets.US_ASCII)
        val targets = broadcastTargets(context)
        val buffer = ByteArray(256)

        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lock = try {
            wifi?.createMulticastLock("audiohub-discover")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {
            null
        }

        try {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 200

                val end = System.currentTimeMillis() + timeoutMs
                var nextSend = 0L
                var firstReplyAt = 0L

                while (System.currentTimeMillis() < end) {
                    val now = System.currentTimeMillis()
                    if (now >= nextSend) {
                        // UDP can drop packets, so ask frequently during the scan.
                        for (target in targets) {
                            try {
                                socket.send(DatagramPacket(request, request.size, target, DISCOVERY_PORT))
                            } catch (_: IOException) {
                            }
                        }
                        nextSend = now + 300
                    }

                    try {
                        val packet = DatagramPacket(buffer, buffer.size)
                        socket.receive(packet)

                        val parts = String(packet.data, 0, packet.length, Charsets.UTF_8).split('|')
                        val address = packet.address.hostAddress
                        if (parts.size >= 3 && parts[0] == REPLY_TAG && address != null) {
                            // The address comes from the reply itself, so it is the one this phone can reach.
                            val pc = Pc(name = parts[1], address = address)
                            found[address] = pc
                            if (firstReplyAt == 0L) firstReplyAt = System.currentTimeMillis()

                            if (earlyStop && preferredName.isNotEmpty() &&
                                pc.name.equals(preferredName, ignoreCase = true)
                            ) {
                                return found.values.toList()
                            }
                        }
                    } catch (_: SocketTimeoutException) {
                        // nothing yet, keep waiting
                    }

                    if (earlyStop && preferredName.isEmpty() && firstReplyAt > 0L &&
                        System.currentTimeMillis() - firstReplyAt >= 350L
                    ) {
                        break
                    }
                }
            }
        } finally {
            try {
                if (lock?.isHeld == true) lock.release()
            } catch (_: Exception) {
            }
        }
        return found.values.toList()
    }

    /**
     * Collects the general broadcast address plus every active IPv4 subnet broadcast
     * (Wi-Fi, hotspot, USB tethering) so discovery works even if activeNetwork is VPN/cellular/null.
     */
    private fun broadcastTargets(context: Context): List<InetAddress> {
        val seen = LinkedHashSet<InetAddress>()
        try {
            seen.add(InetAddress.getByName("255.255.255.255"))
        } catch (_: Exception) {
        }

        // 1. All up, non-loopback IPv4 interfaces (covers Wi-Fi, hotspot & USB tethering directly).
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces != null && interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                for (ia in iface.interfaceAddresses) {
                    val addr = ia.address
                    val bcast = ia.broadcast
                    if (addr is Inet4Address && bcast is Inet4Address) {
                        seen.add(bcast)
                    }
                }
            }
        } catch (_: Exception) {
        }

        // 2. ConnectivityManager networks as fallback (some ROMs hide interfaceAddresses broadcast).
        try {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val nets = mutableListOf<android.net.Network?>()
            nets.add(manager.activeNetwork)
            @Suppress("DEPRECATION")
            manager.allNetworks.forEach { nets.add(it) }
            for (net in nets.distinct()) {
                if (net == null) continue
                val properties = manager.getLinkProperties(net) ?: continue
                properties.linkAddresses.forEach { link ->
                    val address = link.address
                    if (address is Inet4Address && !address.isLoopbackAddress) {
                        val bytes = address.address
                        val ip = ((bytes[0].toInt() and 0xFF) shl 24) or
                            ((bytes[1].toInt() and 0xFF) shl 16) or
                            ((bytes[2].toInt() and 0xFF) shl 8) or
                            (bytes[3].toInt() and 0xFF)
                        val prefix = link.prefixLength
                        if (prefix in 1..30) {
                            val mask = -1 shl (32 - prefix)
                            val broadcast = ip or mask.inv()
                            seen.add(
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
                }
            }
        } catch (_: Exception) {
        }
        return seen.toList()
    }
}
