package com.amnpardaz.firewall.features.firewall_management.domain.repository

interface IpBlockRepository {

    fun updateBlockedIps(ips: List<String>)

    fun isIpBlocked(ip: String): Boolean
}