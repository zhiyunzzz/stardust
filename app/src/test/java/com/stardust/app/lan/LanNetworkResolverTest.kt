package com.stardust.app.lan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LanNetworkResolverTest {
    @Test
    fun selectsPrivateWifiAndFiltersLoopbackVirtualAndTunnel() {
        val candidates = listOf(
            candidate("lo", "127.0.0.1", isLoopback = true, isSiteLocal = false),
            candidate("tun0", "10.8.0.2", isPointToPoint = true),
            candidate("dummy0", "192.168.99.1"),
            candidate("docker0", "172.17.0.1"),
            candidate("rmnet_data0", "10.220.4.5"),
            candidate("wlan0", "169.254.12.34", isSiteLocal = false, isLinkLocal = true),
            candidate("wlan1", "192.168.1.42", isUp = false),
            candidate("wlan0", "192.168.1.23"),
        )

        assertEquals("192.168.1.23", LanNetworkResolver.selectBindAddress(candidates))
    }

    @Test
    fun prefersWlanOverOtherEligibleInterface() {
        val candidates = listOf(
            candidate("usb0", "192.168.42.129"),
            candidate("wlan0", "10.0.0.15"),
        )

        assertEquals("10.0.0.15", LanNetworkResolver.selectBindAddress(candidates))
    }

    @Test
    fun returnsNullWhenOnlyLoopbackOrVirtualExist() {
        val candidates = listOf(
            candidate("lo", "127.0.0.1", isLoopback = true, isSiteLocal = false),
            candidate("veth123", "172.18.0.5"),
            candidate("tun0", "10.9.0.1", isVirtual = true),
            candidate("rmnet0", "10.10.10.10"),
        )

        assertNull(LanNetworkResolver.selectBindAddress(candidates))
    }

    private fun candidate(
        name: String,
        address: String,
        isLoopback: Boolean = false,
        isUp: Boolean = true,
        isVirtual: Boolean = false,
        isPointToPoint: Boolean = false,
        isSiteLocal: Boolean = true,
        isLinkLocal: Boolean = false,
    ) = LanInterfaceCandidate(
        interfaceName = name,
        address = address,
        isLoopback = isLoopback,
        isUp = isUp,
        isVirtual = isVirtual,
        isPointToPoint = isPointToPoint,
        isSiteLocal = isSiteLocal,
        isLinkLocal = isLinkLocal,
    )
}
