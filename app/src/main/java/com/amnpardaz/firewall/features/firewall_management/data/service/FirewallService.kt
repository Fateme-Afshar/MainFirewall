package com.amnpardaz.firewall.features.firewall_management.data.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.Log
import androidx.annotation.RequiresPermission
import androidx.core.app.NotificationCompat
import androidx.core.net.ConnectivityManagerCompat
import androidx.core.app.NotificationManagerCompat
import com.amnpardaz.firewall.R
import com.amnpardaz.firewall.core.data.observers.IpListObserver
import com.amnpardaz.firewall.core.domain.usecase.GetIpListUseCase
import com.amnpardaz.firewall.features.firewall_management.data.observer.FirewallTrafficObserver
import com.amnpardaz.firewall.features.firewall_management.domain.usecases.LastFirewallConnectionStateUseCase
import com.amnpardaz.firewall.features.firewall_management.domain.usecases.UpdateLastFirewallConnectionStateUseCase
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.domain.usecase.GetAllApplicationInformationListUseCase
import com.amnpardaz.firewall.features.managing_device_apps.domain.usecase.UpdateDeviceApplicationUseCase
import com.amnpardaz.firewall.features.managing_device_apps.presentation.app_list.formatBytes
import dagger.hilt.android.AndroidEntryPoint
import eu.faircode.netguard.Allowed
import eu.faircode.netguard.Packet
import eu.faircode.netguard.ServiceSinkhole
import eu.faircode.netguard.Usage
import eu.faircode.netguard.Util
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

@SuppressLint("VpnServicePolicy")
@AndroidEntryPoint
// The NetGard native engine (app/src/main/jni/netguard) resolves its JNI
// symbols by class name (Java_eu_faircode_netguard_ServiceSinkhole_*) and
// calls back into that class, so this service extends the copied NetGard
// ServiceSinkhole host (native jni_* declarations + default callbacks)
// and overrides the callbacks with this app rules below.
class FirewallVpnService : ServiceSinkhole() {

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

    // Native traffic total already reported before this VPN start;
    // displayed traffic is jni_get_traffic() minus this baseline.
    @Volatile
    private var trafficBaseline: Long = 0
    private var vpnInterface: ParcelFileDescriptor? = null

    private var tunnelThread: Thread? = null
    private var usageJob: Job? = null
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
        createJniContext()
        startNotification()
        serviceScope.launch {
            ipListUseCase.ipList().collect { ipList ->
                blockedIps = ipList.toSet()
                // NetGard keeps the tunnel running and only rebuilds the
                // in-memory filters; the native sessions are rechecked
                // against isAddressAllowed, so the TUN is not re-established.
                prepareUidIPFilters()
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
    // under dport 0 for TCP (6), UDP (17) and ICMP (1/58; IPKey normalizes
    // their dport to 0) -- and isAddressAllowed falls back to that entry
    // after the exact NetGard key lookup.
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
                for (protocol in listOf(1, 6, 17, 58)) {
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

    // Called from native code (NetGard ServiceSinkhole.isAddressAllowed).
    // Returning null makes the native engine drop the packet/session;
    // returning an Allowed lets it forward the traffic. The
    // filter/filter_udp/hosts/forward branches of NetGard method have no
    // counterpart in Main (no such preferences or tables there): in Main
    // the running service always applies the IP filters, then falls back
    // to the per-uid Wi-Fi/mobile/roaming decision, exactly like the
    // "!filtered -> mapUidAllowed" tail of NetGard method.
    override fun isAddressAllowed(packet: Packet): Allowed? {
        analyzedCount.incrementAndGet()

        val allowed = checkPacketAllowed(
            packet.version, packet.protocol, packet.dport, packet.daddr, packet.uid
        )
        packet.allowed = allowed

        if (allowed) {
            allowedCount.incrementAndGet()
        } else {
            blockedCount.incrementAndGet()
            Log.d(TAG, "BLOCKED IP: ${packet.daddr}")
        }

        return if (allowed) Allowed() else null
    }

    // Called from native code (NetGard ServiceSinkhole.accountUsage).
    // The native engine reports the accumulated sent/received bytes of a
    // session when it closes and then resets its counters, so the values
    // below are deltas to add, not cumulative totals.
    override fun accountUsage(usage: Usage) {
        val bytes = usage.Sent + usage.Received
        if (bytes <= 0 || usage.Uid <= 0) {
            return
        }

        getApplicationPackages(usage.Uid).forEach { packageName ->
            pendingUsage
                .getOrPut(packageName) { AtomicLong(0) }
                .addAndGet(bytes)
        }
    }

    // Called from native code (NetGard ServiceSinkhole.nativeExit).
    // On a fatal tunnel error NetGard disables itself; mirror that here by
    // turning the firewall off, which stops the VPN through the collector
    // in onCreate. A normal jni_stop does not report an exit.
    override fun nativeExit(reason: String?) {
        Log.w(TAG, "Native exit reason=$reason")
        serviceScope.launch {
            updateLastFirewallConnectionStateUseCase.updateLastFirewallConnectionState(false)
        }
    }

    private fun checkPacketAllowed(
        version: Int, protocol: Int, dport: Int, daddr: String, uid: Int
    ): Boolean {
        // Allow self (NetGard: packet.uid == Process.myUid())
        if (uid == Process.myUid()) {
            return true
        }

        val app = appSettingsByUid[uid]

        // Allow unknown system traffic (NetGard: uid < 2000 and uid not
        // known). The native engine resolves the uid itself (get_uid /
        // getUidQ callback), including for ICMP sessions.
        if (uid < 2000 && app == null) {
            return true
        }

        // "0.0.0.0" in this app Settings list means block all destinations:
        // as a literal destination it never occurs in real traffic, and
        // 0.0.0.0/0 is the usual notation for every IPv4 destination.
        // This deviates from NetGard, whose access rules are literal
        // per-uid addresses with no wildcard (README-fa section 3).
        if (blockedIps.contains("0.0.0.0")) {
            return false
        }

        // IP filters are checked before the general per-uid decision.
        val destinationAddress = try {
            InetAddress.getByName(daddr)
        } catch (_: Exception) {
            null
        }

        if (destinationAddress != null) {
            val exactKey = IPKey(version, protocol, dport, uid)
            val anyPortKey = IPKey(version, protocol, 0, uid)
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
            // NetGard Java: (version << 40) | (protocol << 32) | (dport << 16) | uid
            // Kotlin has no << operator; shifts are the shl infix function
            // (done on Long here and truncated to Int).
            return ((version.toLong() shl 40) or
                    (protocol.toLong() shl 32) or
                    (dport.toLong() shl 16) or
                    uid.toLong()).toInt()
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

    // NetGard ServiceSinkhole.getBuilder + startVPN + startNative, for
    // this app rules: filtering is always on here, subnet routing is off,
    // IPv6 is on. NetGard addAllowedApplication mode (filter off) is not
    // used. Per-blocked-IP /32 routes are not added: the native engine
    // drops blocked destinations itself after isAddressAllowed.
    private fun startVpn() {
        if (tunnelThread != null) {
            return
        }

        val builder = newVpnBuilder()
            .setSession("My Firewall")
            .addAddress("10.0.0.2", 32)
            .addAddress("fd00:1:fd00:1:fd00:1:fd00:1", 128)
            .addRoute("0.0.0.0", 0)
            .addRoute("2000::", 3)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val connectivityManager =
                getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
            builder.setMetered(isMeteredNetwork(connectivityManager))
        }

        for (dns in getDnsServers()) {
            builder.addDnsServer(dns)
        }

        builder.setMtu(jni_get_mtu())

        // NetGard getBuilder with filter on: own traffic bypasses the TUN
        // (forwarded sockets are additionally protected by the engine).
        try {
            builder.addDisallowedApplication(packageName)
        } catch (e: PackageManager.NameNotFoundException) {
            Log.e(TAG, "Disallowed application error", e)
        }

        val tun = builder.establish() ?: return

        vpnInterface = tun
        resetTrafficStatistics()
        trafficBaseline = if (jniContext != 0L) jni_get_traffic(jniContext) else 0
        startUsageUpdater()
        startNotificationUpdates()

        // NetGard startNative with filter on: prepare rules, then start
        prepareUidIPFilters()

        Log.i(TAG, "Starting tunnel thread context=$jniContext")
        jni_start(jniContext, Log.WARN)

        tunnelThread = Thread {
            Log.i(TAG, "Running tunnel context=$jniContext")
            // fwd53=false: this app has no port forwarding (NetGard:
            // mapForward.containsKey(53)); rcode=3 is the NetGard default.
            jni_run(jniContext, tun.fd, false, 3)
            Log.i(TAG, "Tunnel exited")
            tunnelThread = null
        }
        tunnelThread?.start()

        Log.d(TAG, "VPN started")
    }

    // NetGard ServiceSinkhole.stopNative
    private fun stopNativeTunnel() {
        val thread = tunnelThread ?: return

        Log.i(TAG, "Stopping tunnel thread")

        jni_stop(jniContext)

        var joining: Thread? = thread
        while (joining != null && joining.isAlive) {
            try {
                Log.i(TAG, "Joining tunnel thread context=$jniContext")
                joining.join()
            } catch (e: InterruptedException) {
                Log.i(TAG, "Joined tunnel interrupted")
            }
            joining = tunnelThread
        }
        tunnelThread = null

        jni_clear(jniContext)

        Log.i(TAG, "Stopped tunnel thread")
    }

    // NetGard ServiceSinkhole.getDns + Util.getDefaultDNS, without the
    // custom-DNS preferences (this app has none): system DNS servers of
    // the active network with loopback/any-local filtered out, and the
    // NetGard fallback servers when none are found.
    private fun getDnsServers(): List<InetAddress> {
        val listDns = mutableListOf<InetAddress>()

        for (defDns in Util.getDefaultDNS(this)) {
            try {
                val dns = InetAddress.getByName(defDns)
                if (!listDns.contains(dns) &&
                    !(dns.isLoopbackAddress || dns.isAnyLocalAddress)
                ) {
                    listDns.add(dns)
                }
            } catch (e: Exception) {
                Log.e(TAG, "DNS resolve error $defDns", e)
            }
        }

        if (listDns.isEmpty()) {
            try {
                listDns.add(InetAddress.getByName("8.8.8.8"))
                listDns.add(InetAddress.getByName("8.8.4.4"))
                listDns.add(InetAddress.getByName("2001:4860:4860::8888"))
                listDns.add(InetAddress.getByName("2001:4860:4860::8844"))
            } catch (e: Exception) {
                Log.e(TAG, "DNS fallback error", e)
            }
        }

        return listDns
    }

    private fun startUsageUpdater(){
        usageJob?.cancel()
        usageJob = serviceScope.launch {
            while (isActive){
                // accountUsage reports per-session deltas; flush and reset
                // so each delta is added to the database exactly once.
                val snapshot = pendingUsage.entries.map { entry ->
                    entry.key to entry.value.getAndSet(0)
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

                delay(5000.milliseconds)
            }
        }
    }

    private fun resetTrafficStatistics() {

        analyzedCount.set(0)
        allowedCount.set(0)
        blockedCount.set(0)
        totalBytes.set(0)
    }

    // analyzed/allowed/blocked count isAddressAllowed decisions (new
    // sessions plus the native periodic session rechecks), not wire
    // packets; Traffic is the live-polled forwarded TCP/UDP byte total
    // since this VPN start (jni_get_traffic, NetGard accounting units).
    private fun getTrafficNotificationText(): String {

        val analyzed = analyzedCount.get()
        val allowed = allowedCount.get()
        val blocked = blockedCount.get()
        val bytes = totalBytes.get()

        return """
            Analyzed: $analyzed checks
            Allowed: $allowed checks
            Blocked: $blocked checks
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

    @SuppressLint("MissingPermission")
    private fun startNotificationUpdates() {

        notificationJob?.cancel()

        notificationJob = serviceScope.launch {

            while (isActive) {
                if (jniContext != 0L) {
                    val liveTraffic = jni_get_traffic(jniContext) - trafficBaseline
                    totalBytes.set(liveTraffic.coerceAtLeast(0))
                }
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

        usageJob?.cancel()
        usageJob = null

        stopNativeTunnel()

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
        destroyJniContext()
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



