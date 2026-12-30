package com.amnpardaz.firewall.features.firewall_management.data.service

import com.amnpardaz.firewall.core.data.extiontions.formatBytes
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import java.net.Inet4Address
import java.net.InetAddress

/** Snapshot of the active network used by the service's packet decision. */
data class NetworkState(
    val wifi: Boolean,
    val metered: Boolean,
    val connected: Boolean
)

class IPKey(
    val version: Int,
    val protocol: Int,
    dportParam: Int,
    val uid: Int
) {
    val dport: Int = if (protocol == 6 || protocol == 17) dportParam else 0

    override fun equals(other: Any?): Boolean {
        if (other !is IPKey) {
            return false
        }
        return version == other.version &&
                protocol == other.protocol &&
                dport == other.dport &&
                uid == other.uid
    }

    override fun hashCode(): Int {
        return ((version.toLong() shl 40) or
                (protocol.toLong() shl 32) or
                (dport.toLong() shl 16) or
                uid.toLong()).toInt()
    }

    override fun toString(): String {
        return "v$version p$protocol port=$dport uid=$uid"
    }
}

class IPRule(
    private val key: IPKey,
    private val name: String,
    private val block: Boolean,
    private var time: Long,
    private var ttl: Long
) {
    fun isBlocked(): Boolean = block

    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean =
        nowMillis > (time + ttl * 2)

    fun updateExpires(time: Long, ttl: Long) {
        this.time = time
        this.ttl = ttl
    }

    override fun equals(other: Any?): Boolean {
        if (other !is IPRule) {
            return false
        }
        return block == other.block &&
                time == other.time &&
                ttl == other.ttl
    }

    override fun toString(): String = "$key $name"
}

/**
 * Pure, Android-free decision and formatting logic used by [FirewallVpnService].
 * Keeping it separate makes the service's rules testable on the JVM.
 */
object FirewallPolicy {
    const val BLOCK_ALL_IP = "0.0.0.0"
    const val SYSTEM_UID_MAX = 2000
    const val FILTER_TTL_MS = 604_800_000L
    val FILTER_PROTOCOLS = intArrayOf(1, 6, 17, 58)

    fun isAppAllowedOnCurrentNetwork(
        app: AppInformationModel,
        state: NetworkState
    ): Boolean {
        if (!state.connected) {
            return false
        }
        return if (state.metered) app.mobileDataAllowed else app.wifiAllowed
    }

    fun appsFingerprint(apps: List<AppInformationModel>): Long {
        var hash = apps.size.toLong()
        for (app in apps) {
            var h = app.uid.toLong()
            h = h * 31 + app.packageName.hashCode()
            h = h * 31 + if (app.wifiAllowed) 1 else 0
            h = h * 31 + if (app.mobileDataAllowed) 1 else 0
            hash = hash * 31 + h
        }
        return hash
    }

    fun parseBlockedIps(
        ips: Set<String>,
        onInvalidIp: (String) -> Unit = {}
    ): Map<String, InetAddress> {
        val parsed = HashMap<String, InetAddress>(ips.size)
        for (ip in ips) {
            if (ip == BLOCK_ALL_IP) {
                continue
            }
            try {
                parsed[ip] = InetAddress.getByName(ip)
            } catch (_: Exception) {
                onInvalidIp(ip)
            }
        }
        return parsed
    }

    /**
     * Decision order:
     * own app -> unknown system UID -> block-all -> per-UID IP rule -> unknown user app -> network rule
     */
    fun checkPacketAllowed(
        ownUid: Int,
        version: Int,
        protocol: Int,
        dport: Int,
        daddr: String,
        uid: Int,
        appSettingsByUid: Map<Int, AppInformationModel>,
        resolveAppByUid: (Int) -> AppInformationModel?,
        blockAllDestinations: Boolean,
        ipFilters: Map<IPKey, Map<InetAddress, IPRule>>,
        currentNetworkState: () -> NetworkState,
        nowMillis: () -> Long = System::currentTimeMillis
    ): Boolean {
        if (uid == ownUid) {
            return true
        }

        val app = appSettingsByUid[uid] ?: resolveAppByUid(uid)

        if (uid < SYSTEM_UID_MAX && app == null) {
            return true
        }

        if (blockAllDestinations) {
            return false
        }

        val destinationAddress = try {
            InetAddress.getByName(daddr)
        } catch (_: Exception) {
            null
        }

        if (destinationAddress != null) {
            val ipRule = ipFilters[IPKey(version, protocol, dport, uid)]
                ?.get(destinationAddress)
                ?: if (dport != 0) {
                    ipFilters[IPKey(version, protocol, 0, uid)]?.get(destinationAddress)
                } else {
                    null
                }
            if (ipRule != null && !ipRule.isExpired(nowMillis())) {
                return !ipRule.isBlocked()
            }
        }

        if (app == null) {
            return false
        }

        return isAppAllowedOnCurrentNetwork(app, currentNetworkState())
    }

    fun buildTrafficNotificationText(
        analyzed: Long,
        allowed: Long,
        blocked: Long,
        bytes: Long
    ): String {
        return """
            Analyzed: $analyzed checks
            Allowed: $allowed checks
            Blocked: $blocked checks
            Traffic: ${bytes.formatBytes()}
        """.trimIndent()
    }

    /** True when a revoke arrived before any tunnel existed or within the settle window. */
    fun shouldIgnoreRevoke(
        establishedAt: Long,
        nowElapsedRealtime: Long,
        settleMs: Long
    ): Boolean {
        if (establishedAt == 0L) {
            return true
        }
        return nowElapsedRealtime - establishedAt < settleMs
    }
}
