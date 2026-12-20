package com.amnpardaz.firewall.features.firewall_management.domain.manager

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class IpBlockManager @Inject constructor() {

    private val blockedIps =
        java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun update(ips: Collection<String>) {
        blockedIps.clear()
        blockedIps.addAll(ips)
    }

    fun isBlocked(ip: String): Boolean {
        return ip in blockedIps
    }
}
