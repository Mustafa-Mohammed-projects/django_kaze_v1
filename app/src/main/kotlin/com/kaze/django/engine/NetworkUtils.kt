package com.kaze.django.engine

import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkUtils {
    /** Private IPv4 addresses of active interfaces, Wi-Fi and hotspot first. */
    fun localAddresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().asSequence()
            .filter { it.isUp && !it.isLoopback }
            .sortedByDescending { it.name.startsWith("wlan") || it.name.startsWith("ap") }
            .flatMap { it.inetAddresses.asSequence() }
            .filter { it is Inet4Address && it.isSiteLocalAddress }
            .mapNotNull { it.hostAddress }
            .toList()
    }.getOrDefault(emptyList())
}
