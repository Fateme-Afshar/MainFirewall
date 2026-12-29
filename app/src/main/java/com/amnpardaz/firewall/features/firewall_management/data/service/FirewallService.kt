package com.amnpardaz.firewall.features.firewall_management.data.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import android.system.OsConstants
import android.util.Log
import androidx.annotation.RequiresPermission
import androidx.core.app.NotificationCompat
import androidx.core.net.ConnectivityManagerCompat
import androidx.core.app.NotificationManagerCompat
import com.amnpardaz.firewall.R
import com.amnpardaz.firewall.core.data.observers.IpListObserver
import com.amnpardaz.firewall.core.domain.usecase.GetIpListUseCase
import com.amnpardaz.firewall.features.firewall_management.data.observer.FirewallTrafficObserver
import com.amnpardaz.firewall.features.firewall_management.data.parser.IPv4PacketParser
import com.amnpardaz.firewall.features.firewall_management.data.parser.IPv6PacketParser
import com.amnpardaz.firewall.features.firewall_management.domain.model.PacketInfo
import com.amnpardaz.firewall.features.firewall_management.domain.usecases.LastFirewallConnectionStateUseCase
import com.amnpardaz.firewall.features.firewall_management.domain.usecases.UpdateLastFirewallConnectionStateUseCase
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.domain.usecase.GetAllApplicationInformationListUseCase
import com.amnpardaz.firewall.features.managing_device_apps.domain.usecase.UpdateDeviceApplicationUseCase
import com.amnpardaz.firewall.features.managing_device_apps.presentation.app_list.formatBytes
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

@SuppressLint("VpnServicePolicy")
@AndroidEntryPoint
class FirewallVpnService : VpnService() {

    companion object {
        const val ACTION_STOP_VPN =
            "com.amnpardaz.firewall.ACTION_STOP_VPN"
        private const val CHANNEL_ID = "firewall_channel"
        private const val NOTIFICATION_ID = 1
        private const val TAG = "Firewall"
    }

    private val serviceScope =
        CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val analyzedCount = AtomicLong(0)
    private val allowedCount = AtomicLong(0)
    private val blockedCount = AtomicLong(0)
    private val totalBytes = AtomicLong(0)
    private var vpnInterface: ParcelFileDescriptor? = null

    private var packetJob: Job? = null
    private var notificationJob: Job? = null

    @Volatile
    private var blockedIps: Set<String> = emptySet()

    @Inject
    lateinit var firewallTrafficObserver: FirewallTrafficObserver

    @Inject
    lateinit var ipListObserver: IpListObserver

    @Inject
    lateinit var ipListUseCase: GetIpListUseCase

    @Inject
    lateinit var lastFirewallConnectionStateUseCase: LastFirewallConnectionStateUseCase

    @Inject
    lateinit var updateLastFirewallConnectionStateUseCase: UpdateLastFirewallConnectionStateUseCase

    @Inject
    lateinit var updateDeviceApplicationUseCase: UpdateDeviceApplicationUseCase

    @Inject
    lateinit var getAllApplicationInformationListUseCase: GetAllApplicationInformationListUseCase

    @Volatile
    private var appNetworkSettings =
        emptyMap<String, AppInformationModel>()

    // NetGard ServiceSinkhole mapUidAllowed/mapUidKnown are keyed by uid;
    // packet owner is also resolved by uid (getConnectionOwnerUid).
    @Volatile
    private var appSettingsByUid =
        emptyMap<Int, AppInformationModel>()

    // NetGard ServiceSinkhole.mapUidIPFilters: IPKey -> (address -> IPRule)
    @Volatile
    private var mapUidIPFilters: Map<IPKey, Map<InetAddress, IPRule>> =
        emptyMap()

    private val pendingUsage =
        ConcurrentHashMap<String, AtomicLong>()

    override fun onCreate() {
        super.onCreate()
        startNotification()
        serviceScope.launch {
            ipListUseCase.ipList().collect { ipList ->
                blockedIps = ipList.toSet()
                prepareUidIPFilters()
                updateRoutes()
            }
        }

        serviceScope.launch {
            getAllApplicationInformationListUseCase.getAllApps().collect { appList ->
                appNetworkSettings = appList.associateBy { item -> item.packageName }
                appSettingsByUid = appList.associateBy { item -> item.uid }
                prepareUidIPFilters()
            }
        }

        serviceScope.launch {
            lastFirewallConnectionStateUseCase.isFirewallConnected().collect { isConnected ->
                if (isConnected) {
                    startNotification()
                    startVpn()
                } else {
                    stopVpn()
                    stopNotification()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    // NetGard ServiceSinkhole.getAllowedRules state (Util.isWifiActive /
    // isMeteredNetwork / isRoaming), read fresh for every packet like the
    // previous Main getCurrentNetworkType() call in the packet loop.
    private data class NetworkState(
        val wifi: Boolean,
        val metered: Boolean,
        val roaming: Boolean,
        val connected: Boolean
    )

    @RequiresPermission(Manifest.permission.ACCESS_NETWORK_STATE)
    private fun getNetworkState(): NetworkState {
        val connectivityManager =
            getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager

        val connected = connectivityManager.activeNetwork != null
        val wifi = connected && isWifiActive(connectivityManager)

        var metered = connected && isMeteredNetwork(connectivityManager)
        // NetGard getAllowedRules: if (wifi && !use_metered) metered = false;
        // Main has no use_metered preference, so that branch always applies.
        if (wifi) {
            metered = false
        }

        val roaming = connected && isRoaming(connectivityManager)

        return NetworkState(
            wifi = wifi,
            metered = metered,
            roaming = roaming,
            connected = connected
        )
    }

    // NetGard Util.isWifiActive (active network is Wi-Fi)
    @RequiresPermission(Manifest.permission.ACCESS_NETWORK_STATE)
    private fun isWifiActive(connectivityManager: ConnectivityManager): Boolean {
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities =
            connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    // NetGard Util.isMeteredNetwork
    private fun isMeteredNetwork(connectivityManager: ConnectivityManager): Boolean {
        return ConnectivityManagerCompat.isActiveNetworkMetered(connectivityManager)
    }

    // NetGard Util.isRoaming
    @Suppress("DEPRECATION")
    private fun isRoaming(connectivityManager: ConnectivityManager): Boolean {
        val networkInfo = connectivityManager.activeNetworkInfo
        return networkInfo != null && networkInfo.isRoaming
    }

    // NetGard ServiceSinkhole.getAllowedRules, per-app form:
    //   boolean blocked = (metered ? rule.other_blocked : rule.wifi_blocked);
    //   if ((!blocked || (screen && last_interactive)) &&
    //           (!metered || !(rule.roaming && roaming)) &&
    //           (!lockdown || rule.lockdown))
    //       listAllowed.add(rule);
    // Main has no screen/lockdown rule fields, so those terms are absent.
    // Here wifi_blocked == !wifiAllowed, other_blocked == !mobileDataAllowed
    // and rule.roaming == roamingBlocked.
    private fun isAppAllowedOnCurrentNetwork(
        app: AppInformationModel, state: NetworkState
    ): Boolean {
        if (!state.connected) {
            return false
        }

        val blocked = if (state.metered) !app.mobileDataAllowed else !app.wifiAllowed

        return !blocked && (!state.metered || !(app.roamingBlocked && state.roaming))
    }

    // NetGard ServiceSinkhole.prepareUidIPFilters(String dname) with
    // dname == null (full load; the partial DNS-update path has no
    // counterpart in Main because Main has no dns table).
    // NetGard loads rows from the access table (DatabaseHelper.getAccessDns);
    // Main's existing source of blocked addresses is the global list entered
    // in Settings and collected above into blockedIps. NetGard has no
    // "all applications" IP rule: an IPKey always contains one uid, so the
    // same address must be registered for every uid (README-fa section 3).
    // That per-uid registration happens here for every known app uid.
    // Main's address list carries no protocol/dport (unlike NetGard access
    // rows, which are created per packet), so each address is registered
    // under dport 0 for TCP (6) and UDP (17) -- the only protocols with
    // port numbers, see IPKey below -- and isAddressAllowed falls back to
    // that entry after the exact NetGard key lookup.
    private fun prepareUidIPFilters() {
        if (blockedIps.isEmpty() || appSettingsByUid.isEmpty()) {
            mapUidIPFilters = emptyMap()
            return
        }

        val newFilters = mutableMapOf<IPKey, MutableMap<InetAddress, IPRule>>()
        val time = System.currentTimeMillis()
        // NetGard prepareUidIPFilters default when ttl is null:
        //   long ttl = 7 * 24 * 3600 * 1000L
        val ttl = 7 * 24 * 3600 * 1000L

        for (ip in blockedIps) {
            val inetAddress = try {
                InetAddress.getByName(ip)
            } catch (_: Exception) {
                continue
            }
            val version = if (inetAddress is Inet4Address) 4 else 6

            for (uid in appSettingsByUid.keys) {
                for (protocol in listOf(6, 17)) {
                    val key = IPKey(version, protocol, 0, uid)
                    val filtersForKey = newFilters.getOrPut(key) { mutableMapOf() }

                    val existing = filtersForKey[inetAddress]
                    if (existing == null || !existing.isBlocked()) {
                        filtersForKey[inetAddress] =
                            IPRule(key, "$ip/$inetAddress", true, time, ttl)
                    } else {
                        existing.updateExpires(time, ttl)
                    }
                }
            }
        }

        mapUidIPFilters = newFilters
    }

    // NetGard ServiceSinkhole.isAddressAllowed, returning the boolean
    // Packet.allowed decision. The filter/filter_udp/hosts/forward branches
    // have no counterpart in Main (no such preferences or tables there):
    // in Main the running service always applies the IP filters, then falls
    // back to the per-uid Wi-Fi/mobile/roaming decision, exactly like the
    // "!filtered -> mapUidAllowed" tail of NetGard's method.
    private fun isAddressAllowed(info: PacketInfo, uid: Int): Boolean {
        // Allow self (NetGard: packet.uid == Process.myUid())
        if (uid == Process.myUid()) {
            return true
        }

        val app = appSettingsByUid[uid]

        // Allow unknown system traffic (NetGard: uid < 2000 and uid not
        // known). Only TCP/UDP packets reach this point in Main, because
        // getApplicationUid already returns -1 for every other protocol,
        // which is NetGard's isSupported(TCP/UDP) subset.
        if (uid < 2000 && app == null) {
            return true
        }

        // IP filters are checked before the general per-uid decision.
        val destinationAddress = try {
            InetAddress.getByName(info.destinationIp)
        } catch (_: Exception) {
            null
        }

        if (destinationAddress != null) {
            val exactKey = IPKey(info.version, info.protocol, info.destinationPort, uid)
            val anyPortKey = IPKey(info.version, info.protocol, 0, uid)
            for (key in listOf(exactKey, anyPortKey)) {
                val ipRule = mapUidIPFilters[key]?.get(destinationAddress)
                if (ipRule != null && !ipRule.isExpired()) {
                    return !ipRule.isBlocked()
                }
            }
        }

        if (app == null) {
            // NetGard: no rules for this uid -> packet.allowed stays false
            return false
        }

        return isAppAllowedOnCurrentNetwork(app, getNetworkState())
    }

    // NetGard ServiceSinkhole.IPKey (private class there)
    private class IPKey(
        val version: Int,
        val protocol: Int,
        dportParam: Int,
        val uid: Int
    ) {
        // Only TCP (6) and UDP (17) have port numbers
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
            return (version << 40) or (protocol << 32) or (dport << 16) or uid
        }

        override fun toString(): String {
            return "v$version p$protocol port=$dport uid=$uid"
        }
    }

    // NetGard ServiceSinkhole.IPRule (private class there)
    private class IPRule(
        private val key: IPKey,
        private val name: String,
        private val block: Boolean,
        private var time: Long,
        private var ttl: Long
    ) {
        fun isBlocked(): Boolean {
            return block
        }

        fun isExpired(): Boolean {
            return System.currentTimeMillis() > (time + ttl * 2)
        }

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

        override fun toString(): String {
            return "$key $name"
        }
    }

    private fun updateRoutes() {
        val builder = Builder()
            .setSession("My Firewall")
            .setMtu(1500)
            .addAddress("10.0.0.2", 32)
            .addRoute("0.0.0.0", 0)

        blockedIps.forEach { ip ->
            if (ip != "0.0.0.0")
                builder.addRoute(ip, 32)
        }

        val tun = builder.establish() ?: return

        vpnInterface = tun
    }

    private fun startVpn() {

        // if (vpnInterface != null) return

        val builder = Builder()
            .setSession("My Firewall")
            .setMtu(1500)
            .addAddress("10.0.0.2", 32)
            .addRoute("0.0.0.0", 0)

        blockedIps.forEach { ip ->
            if (ip != "0.0.0.0")
                builder.addRoute(ip, 32)
        }

        val tun = builder.establish() ?: return

        vpnInterface = tun
        resetTrafficStatistics()
        startUsageUpdater()
        startNotificationUpdates()

        packetJob = serviceScope.launch {

            val input = FileInputStream(tun.fileDescriptor)
            val packet = ByteArray(32767)

            try {

                while (isActive) {

                    val length = input.read(packet)

                    if (length <= 0) continue

                    analyzedCount.incrementAndGet()
                    totalBytes.addAndGet(length.toLong())

                    val version = (packet[0].toInt() ushr 4) and 0x0F

                    val info = when (version) {
                        4 -> IPv4PacketParser.parse(packet, length)
                        6 -> IPv6PacketParser.parse(packet, length)
                        else -> null
                    } ?: continue

                    val uid = getApplicationUid(info)

                    if (uid == -1) {
                        blockedCount.incrementAndGet()
                        continue
                    }

                    val packageNames = getApplicationPackages(uid)

                    packageNames.forEach { item ->
                        pendingUsage
                            .getOrPut(item) { AtomicLong(0) }
                            .addAndGet(length.toLong())
                    }

                    // NetGard isAddressAllowed order: per-uid IP filter first,
                    // then the general Wi-Fi/mobile/roaming decision.
                    val isAllowed = isAddressAllowed(info, uid)

                    if (!isAllowed) {

                        blockedCount.incrementAndGet()

                        Log.d(TAG, "BLOCKED IP: ${info.destinationIp}")

                        continue
                    }

                    // 5. Traffic is allowed
                    allowedCount.incrementAndGet()
                    //todo forward traffic
                }

            } catch (e: IOException) {

                if (isActive) {
                    Log.e(TAG, "Packet reader error", e)
                }

            } catch (e: Exception) {

                if (isActive) {
                    Log.e(TAG, "VPN processing error", e)
                }

            } finally {

                try {
                    input.close()
                } catch (e: IOException) {
                    Log.e(TAG, "Error closing packet input", e)
                }
            }
        }

        Log.d(TAG, "VPN started")
    }

    private fun startUsageUpdater(){
        serviceScope.launch {
            while (isActive){
                val snapshot = pendingUsage.entries.map { entry ->
                    entry.key to entry.value.get()
                }

                snapshot.forEach { (packageName, bytes) ->

                    if (bytes > 0) {
                        updateDeviceApplicationUseCase
                            .updateInternetUsageAfterFirewall(
                                packageName,
                                bytes
                            )
                    }
                }
            }
        }
    }

    private fun resetTrafficStatistics() {

        analyzedCount.set(0)
        allowedCount.set(0)
        blockedCount.set(0)
        totalBytes.set(0)
    }

    private fun getTrafficNotificationText(): String {

        val analyzed = analyzedCount.get()
        val allowed = allowedCount.get()
        val blocked = blockedCount.get()
        val bytes = totalBytes.get()

        return """
            Analyzed: $analyzed packets
            Allowed: $allowed packets
            Blocked: $blocked packets
            Traffic: ${formatBytes(bytes)}
        """.trimIndent()
    }

    private fun getApplicationPackages(uid: Int): List<String> {
        if (uid == -1) {
            return emptyList()
        }

        return try {
            packageManager.getPackagesForUid(uid)?.toList()
                ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun getApplicationUid(info: PacketInfo): Int {
        if (info.sourcePort == -1 || info.destinationPort == -1) {
            return -1
        }

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val protocol = when (info.protocol) {
                6 -> OsConstants.IPPROTO_TCP
                17 -> OsConstants.IPPROTO_UDP
                else -> return -1
            }
            try {
                val connectivityManager = getSystemService(
                    ConnectivityManager::class.java
                )
                connectivityManager?.getConnectionOwnerUid(
                    protocol,
                    InetSocketAddress(info.sourceIp, info.sourcePort),
                    InetSocketAddress(info.destinationIp, info.destinationPort)
                ) ?: -1
            } catch (e: SecurityException) {
                Log.w(TAG, "Cannot get connection owner UID: ${e.message}")
                -1
            } catch (e: Exception) {
                Log.w(TAG, "Error getting connection owner UID: ${e.message}")
                -1
            }
        } else {
            -1
        }
    }

    @SuppressLint("MissingPermission")
    private fun startNotificationUpdates() {

        notificationJob?.cancel()

        notificationJob = serviceScope.launch {

            while (isActive) {
                firewallTrafficObserver.lastTrafficValueSate.value = totalBytes.get()

                val notification = NotificationCompat.Builder(
                    this@FirewallVpnService,
                    CHANNEL_ID
                )
                    .setSmallIcon(R.drawable.ic_logo)
                    .setContentTitle("Firewall Active")
                    .setContentText(
                        getTrafficNotificationText()
                    )
                    .setStyle(
                        NotificationCompat.BigTextStyle()
                            .bigText(
                                getTrafficNotificationText()
                            )
                    ).addAction(android.R.drawable.ic_lock_lock, "Stop", stopServiceFromOutOfApp())
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .build()


                NotificationManagerCompat.from(
                    this@FirewallVpnService
                ).notify(NOTIFICATION_ID, notification)

                delay(5000.milliseconds)
            }
        }
    }

    fun stopServiceFromOutOfApp(): PendingIntent? {
        val stopIntent = Intent(
            this,
            FirewallVpnService::class.java
        ).apply {
            action = ACTION_STOP_VPN
        }

        return PendingIntent.getService(
            this,
            0,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        if (intent?.action == ACTION_STOP_VPN) {
            serviceScope.launch {
                updateLastFirewallConnectionStateUseCase.updateLastFirewallConnectionState(false)
            }

            stopVpn()
            stopNotification()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            serviceScope.cancel()
            return START_NOT_STICKY
        }

        try {
            startNotification()
        } catch (e: Exception) {
            Log.e(TAG, "Error starting foreground notification", e)
        }

        //  startVpn()

        return START_NOT_STICKY
    }

    private fun stopVpn() {

        Log.d(TAG, "Stopping VPN...")

        notificationJob?.cancel()
        notificationJob = null

        packetJob?.cancel()
        packetJob = null

        vpnInterface?.let { vpn ->
            try {
                vpn.close()
                Log.d(TAG, "VPN interface closed: ${vpn.fileDescriptor.valid()}")
            } catch (e: Exception) {
                Log.e(TAG, "Error closing VPN interface", e)
            }
        }

        vpnInterface = null

        blockedIps = emptySet()
        mapUidIPFilters = emptyMap()
    }

    private fun stopNotification() {
        val notificationManager =
            getSystemService(NOTIFICATION_SERVICE) as NotificationManager

        notificationManager.cancel(NOTIFICATION_ID)
    }

    override fun onDestroy() {

        stopVpn()
        stopNotification()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startNotification() {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

            val channel = NotificationChannel(
                CHANNEL_ID,
                "Firewall Service",
                NotificationManager.IMPORTANCE_LOW
            )

            getSystemService(NotificationManager::class.java)
                ?.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Firewall Active")
            .setContentText("Firewall service is running")
            .setSmallIcon(R.drawable.ic_logo)
            .addAction(android.R.drawable.ic_lock_lock, "Stop", stopServiceFromOutOfApp())
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }
}



