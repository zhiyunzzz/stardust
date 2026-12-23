package com.stardust.app.lan

import java.net.Inet4Address
import java.net.NetworkInterface

/** Snapshot of one network interface address candidate for pure JVM filtering. */
data class LanInterfaceCandidate(
    val interfaceName: String,
    val address: String,
    val isLoopback: Boolean,
    val isUp: Boolean,
    val isVirtual: Boolean,
    val isPointToPoint: Boolean,
    val isSiteLocal: Boolean,
    val isLinkLocal: Boolean,
)

/**
 * Selects a LAN-reachable private IPv4 bind address and strictly excludes
 * loopback, virtual, tunnel, cellular, link-local, and down interfaces.
 *
 * Returns `null` when no suitable LAN interface is available; callers must
 * fail explicitly rather than falling back to `0.0.0.0` or `127.0.0.1`.
 */
object LanNetworkResolver {
    private val EXCLUDED_NAME_PREFIXES = listOf(
        "lo",
        "tun",
        "tap",
        "utun",
        "ppp",
        "wg",
        "dummy",
        "rmnet",
        "ccmni",
        "pdp",
        "veth",
        "docker",
        "br-",
        "virbr",
        "p2p",
        "awdl",
        "sit",
        "ip6tnl",
        "clat",
    )

    private val PREFERRED_NAME_PREFIXES = listOf(
        "wlan",
        "ap",
        "swlan",
        "eth",
        "en",
    )

    fun discoverBindAddress(): String? {
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull()
            ?: return null
        val candidates = ArrayList<LanInterfaceCandidate>()
        while (interfaces.hasMoreElements()) {
            val iface = interfaces.nextElement()
            val name = iface.name.orEmpty()
            val isUp = runCatching { iface.isUp }.getOrDefault(false)
            val isLoopback = runCatching { iface.isLoopback }.getOrDefault(false)
            val isVirtual = runCatching { iface.isVirtual }.getOrDefault(false)
            val isP2p = runCatching { iface.isPointToPoint }.getOrDefault(false)
            val addresses = runCatching { iface.inetAddresses }.getOrNull() ?: continue
            while (addresses.hasMoreElements()) {
                val addr = addresses.nextElement()
                if (addr !is Inet4Address) continue
                candidates.add(
                    LanInterfaceCandidate(
                        interfaceName = name,
                        address = addr.hostAddress.orEmpty(),
                        isLoopback = isLoopback || addr.isLoopbackAddress,
                        isUp = isUp,
                        isVirtual = isVirtual,
                        isPointToPoint = isP2p,
                        isSiteLocal = addr.isSiteLocalAddress,
                        isLinkLocal = addr.isLinkLocalAddress,
                    ),
                )
            }
        }
        return selectBindAddress(candidates)
    }

    fun selectBindAddress(candidates: List<LanInterfaceCandidate>): String? {
        return candidates
            .asSequence()
            .filter(::isEligible)
            .sortedWith(
                compareByDescending<LanInterfaceCandidate> { isPreferredInterface(it.interfaceName) }
                    .thenBy { it.interfaceName.lowercase() }
                    .thenBy { it.address },
            )
            .firstOrNull()
            ?.address
    }

    internal fun isEligible(candidate: LanInterfaceCandidate): Boolean {
        if (!candidate.isUp) return false
        if (candidate.isLoopback || candidate.isVirtual || candidate.isPointToPoint || candidate.isLinkLocal) {
            return false
        }
        val lowerName = candidate.interfaceName.trim().lowercase()
        if (lowerName.isEmpty() || EXCLUDED_NAME_PREFIXES.any { lowerName.startsWith(it) }) {
            return false
        }
        if (!isPrivateIpv4(candidate.address)) return false
        return candidate.isSiteLocal
    }

    internal fun isPreferredInterface(name: String): Boolean {
        val lower = name.trim().lowercase()
        return PREFERRED_NAME_PREFIXES.any { lower.startsWith(it) }
    }

    internal fun isPrivateIpv4(address: String): Boolean {
        val parts = address.split('.')
        if (parts.size != 4) return false
        val octets = IntArray(4)
        for (i in 0 until 4) {
            val part = parts[i]
            if (part.isEmpty() || part.length > 3 || part.any { it !in '0'..'9' }) return false
            if (part.length > 1 && part[0] == '0') return false
            val value = part.toIntOrNull() ?: return false
            if (value !in 0..255) return false
            octets[i] = value
        }
        return when (octets[0]) {
            10 -> true
            172 -> octets[1] in 16..31
            192 -> octets[1] == 168
            else -> false
        }
    }
}
