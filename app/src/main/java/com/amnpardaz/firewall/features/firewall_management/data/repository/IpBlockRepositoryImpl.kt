package com.amnpardaz.firewall.features.firewall_management.data.repository

import com.amnpardaz.firewall.features.firewall_management.domain.manager.IpBlockManager
import com.amnpardaz.firewall.features.firewall_management.domain.repository.IpBlockRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class IpBlockRepositoryImpl @Inject constructor(
    private val manager: IpBlockManager,
   // private val blockedIpDao: BlockedIpDao? = null
) : IpBlockRepository {

    private val scope = CoroutineScope(Dispatchers.IO)

    init {
        /*scope.launch {
            blockedIpDao?.getEnabledIpAddresses()?.let { ips ->
                manager.update(ips)
            }
        }*/
    }

    override fun updateBlockedIps(ips: List<String>) {
        val normalizedIps = ips.mapNotNull(::normalizeIpv4)
        manager.update(normalizedIps)

        /*blockedIpDao?.let { dao ->
            scope.launch {
                dao.clearAll()
                dao.insertAll(normalizedIps.map { BlockedIpEntity(ipAddress = it) })
            }
        }*/
    }

    override fun isIpBlocked(ip: String): Boolean {
        val normalizedIp = normalizeIpv4(ip) ?: return false
        return manager.isBlocked(normalizedIp)
    }

    private fun normalizeIpv4(ip: String): String? {
        val parts = ip.split(".")
        if (parts.size != 4) return null
        val octets = parts.map {
            it.toIntOrNull()?.takeIf { value -> value in 0..255 }
                ?: return null
        }
        return octets.joinToString(".")
    }
}
