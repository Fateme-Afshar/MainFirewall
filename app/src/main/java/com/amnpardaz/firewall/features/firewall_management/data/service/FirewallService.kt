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
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.annotation.RequiresPermission
import androidx.core.app.NotificationCompat
import androidx.core.net.ConnectivityManagerCompat
import androidx.core.app.NotificationManagerCompat
import com.amnpardaz.firewall.R
import com.amnpardaz.firewall.core.domain.usecase.GetIpListUseCase
import com.amnpardaz.firewall.features.firewall_management.data.observer.FirewallTrafficObserver
import com.amnpardaz.firewall.features.firewall_management.domain.usecases.LastFirewallConnectionStateUseCase
import com.amnpardaz.firewall.features.firewall_management.domain.usecases.UpdateLastFirewallConnectionStateUseCase
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.domain.usecase.GetAllApplicationInformationListUseCase
import com.amnpardaz.firewall.features.managing_device_apps.domain.usecase.UpdateDeviceApplicationUseCase
import com.amnpardaz.firewall.core.data.extiontions.formatBytes
import dagger.hilt.android.AndroidEntryPoint
import eu.faircode.netguard.Allowed
import eu.faircode.netguard.Packet
import eu.faircode.netguard.ServiceSinkhole
import eu.faircode.netguard.Usage
import eu.faircode.netguard.Util
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

@SuppressLint("VpnServicePolicy")
@AndroidEntryPoint
class FirewallVpnService : ServiceSinkhole() {

    companion object {
        const val ACTION_STOP_VPN =
            "com.amnpardaz.firewall.ACTION_STOP_VPN"
        private const val CHANNEL_ID = "firewall_channel"
        private const val NOTIFICATION_ID = 1
        private const val TAG = "Firewall"
        private const val BLOCK_ALL_IP = "0.0.0.0"
        private const val FILTER_TTL_MS = 604_800_000L
        private const val ACTIVE_POLL_MS = 5_000L
        private const val IDLE_POLL_MS = 30_000L
        private const val IDLE_POLLS_BEFORE_BACKOFF = 2
        private const val NETWORK_STATE_MAX_AGE_MS = 2_000L
        // A revoke delivered this close to our own establish() belongs to a session we replaced
        // (VpnService.prepare() also dispatches one), not to the tunnel currently running.
        private const val REVOKE_SETTLE_MS = 2_000L
        private val FILTER_PROTOCOLS = intArrayOf(1, 6, 17, 58)
    }

    private val serviceScope =
        CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val analyzedCount = AtomicLong(0)
    private val allowedCount = AtomicLong(0)
    private val blockedCount = AtomicLong(0)
    private val totalBytes = AtomicLong(0)

    @Volatile
    private var trafficBaseline: Long = 0
    private var vpnInterface: ParcelFileDescriptor? = null

    @Volatile
    private var tunnelThread: Thread? = null

    /** When the current session was established; 0 while no tunnel of ours exists. */
    @Volatile
    private var tunnelEstablishedAt = 0L

    private val tunnelStateLock = Any()
    private val tunnelLifecycleLock = Any()

    private var maintenanceJob: Job? = null

    private val connectivityManager: ConnectivityManager by lazy {
        getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            freshNetworkState()
        }

        override fun onCapabilitiesChanged(
            network: Network,
            capabilities: NetworkCapabilities
        ) {
            freshNetworkState()
        }

        override fun onLost(network: Network) {
            freshNetworkState()
        }
    }

    @Volatile
    private var cachedNetworkState: NetworkState? = null

    @Volatile
    private var networkStateRefreshedAtMs = 0L

    @Volatile
    private var blockAllDestinations = false

    @Volatile
    private var parsedBlockedIps: Map<String, InetAddress> = emptyMap()

    @Volatile
    private var lastAppsFingerprint: Long? = null

    @Volatile
    private var lastNotificationText: String? = null

    @Volatile
    private var notificationChannelCreated = false

    private val packagesByUid = ConcurrentHashMap<Int, List<String>>()

    private val stopPendingIntent: PendingIntent by lazy {
        val stopIntent = Intent(this, FirewallVpnService::class.java).apply {
            action = ACTION_STOP_VPN
        }
        PendingIntent.getService(
            this,
            0,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    @Volatile
    private var blockedIps: Set<String> = emptySet()

    @Inject
    lateinit var firewallTrafficObserver: FirewallTrafficObserver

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
    private var appSettingsByUid =
        emptyMap<Int, AppInformationModel>()

    @Volatile
    private var appSettingsByPackage =
        emptyMap<String, AppInformationModel>()

    private val uidByPackage = ConcurrentHashMap<String, Int>()

    @Volatile
    private var mapUidIPFilters: Map<IPKey, Map<InetAddress, IPRule>> =
        emptyMap()

    private val pendingUsage =
        ConcurrentHashMap<String, AtomicLong>()

    private val usageFlushMutex = Mutex()

    override fun onCreate() {
        super.onCreate()
        if (!isNativeLoaded()) {
            Log.e(TAG, "Native engine unavailable; stopping service")
            // startFireWall() used startForegroundService(), so the service still owes the system a
            // startForeground() call even though it is giving up. Returning without it crashes the
            // whole app a few seconds later with RemoteServiceException.
            try {
                startNotification()
            } catch (e: Exception) {
                Log.e(TAG, "Error starting foreground notification", e)
            }
            stopSelf()
            return
        }
        createJniContext()
        registerNetworkStateCallback()
        try {
            startNotification()
        } catch (e: Exception) {
            Log.e(TAG, "Error starting foreground notification", e)
        }
        serviceScope.launch {
            ipListUseCase.ipList().collect { ipList ->
                try {
                    val newBlockedIps = ipList.toSet()
                    if (newBlockedIps == blockedIps) {
                        return@collect
                    }
                    blockedIps = newBlockedIps
                    blockAllDestinations = newBlockedIps.contains(BLOCK_ALL_IP)
                    parsedBlockedIps = parseBlockedIps(newBlockedIps)
                    prepareUidIPFilters()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to apply blocked IP list", e)
                }
            }
        }

        serviceScope.launch {
            getAllApplicationInformationListUseCase.getAllApps().collect { appList ->
                try {
                    val fingerprint = appsFingerprint(appList)
                    if (fingerprint == lastAppsFingerprint) {
                        return@collect
                    }
                    lastAppsFingerprint = fingerprint
                    appSettingsByUid = appList.associateBy { item -> item.uid }
                    appSettingsByPackage = appList.associateBy { item -> item.packageName }
                    prepareUidIPFilters()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to apply app list", e)
                }
            }
        }

        serviceScope.launch {
            lastFirewallConnectionStateUseCase.isFirewallConnected().distinctUntilChanged().collect { isConnected ->
                try {
                    if (isConnected) {
                        startNotification()
                        startVpn()
                    } else {
                        stopVpn()
                        stopNotification()
                        stopForeground(STOP_FOREGROUND_REMOVE)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to apply firewall connection state=$isConnected", e)
                }
            }
        }
    }

    private data class NetworkState(
        val wifi: Boolean,
        val metered: Boolean,
        val connected: Boolean
    )

    @RequiresPermission(Manifest.permission.ACCESS_NETWORK_STATE)
    private fun getNetworkState(): NetworkState {
        val network = connectivityManager.activeNetwork
            ?: return NetworkState(
                wifi = false,
                metered = false,
                connected = false
            )

        val capabilities = connectivityManager.getNetworkCapabilities(network)
        val wifi = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ?: false

        val metered = !wifi && isMeteredNetwork()

        return NetworkState(
            wifi = wifi,
            metered = metered,
            connected = true
        )
    }

    private fun isMeteredNetwork(): Boolean {
        return ConnectivityManagerCompat.isActiveNetworkMetered(connectivityManager)
    }

    private fun currentNetworkState(): NetworkState {
        val cached = cachedNetworkState
        val now = SystemClock.elapsedRealtime()
        return if (cached != null &&
            now - networkStateRefreshedAtMs < NETWORK_STATE_MAX_AGE_MS
        ) {
            cached
        } else {
            freshNetworkState()
        }
    }

    private fun freshNetworkState(): NetworkState {
        return try {
            val state = getNetworkState()
            cachedNetworkState = state
            networkStateRefreshedAtMs = SystemClock.elapsedRealtime()
            state
        } catch (e: Exception) {
            Log.w(TAG, "Failed to refresh network state", e)
            cachedNetworkState ?: NetworkState(
                wifi = false,
                metered = false,
                connected = false
            )
        }
    }

    private fun registerNetworkStateCallback() {
        try {
            freshNetworkState()
            connectivityManager.registerDefaultNetworkCallback(networkCallback)
        } catch (e: Exception) {
            Log.w(TAG, "Network callback unavailable; timed refresh fallback", e)
        }
    }

    private fun unregisterNetworkStateCallback() {
        try {
            connectivityManager.unregisterNetworkCallback(networkCallback)
        } catch (_: Exception) {
        }
    }

    private fun appsFingerprint(apps: List<AppInformationModel>): Long {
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

    private fun isAppAllowedOnCurrentNetwork(
        app: AppInformationModel, state: NetworkState
    ): Boolean {
        if (!state.connected) {
            return false
        }

        return if (state.metered) app.mobileDataAllowed else app.wifiAllowed
    }
    private fun parseBlockedIps(ips: Set<String>): Map<String, InetAddress> {
        val parsed = HashMap<String, InetAddress>(ips.size)
        for (ip in ips) {
            if (ip == BLOCK_ALL_IP) {
                continue
            }
            try {
                parsed[ip] = InetAddress.getByName(ip)
            } catch (e: Exception) {
                Log.w(TAG, "Ignoring invalid blocked IP: $ip", e)
            }
        }
        return parsed
    }

    private fun prepareUidIPFilters() {
        val addresses = parsedBlockedIps.values
        val uids = mutableSetOf<Int>()
        for (app in appSettingsByPackage.values) {
            val uid = if (app.uid > 0) {
                app.uid
            } else {
                resolveUidByPackage(app.packageName)
            }
            if (uid > 0) {
                uids += uid
            }
        }
        uids += appSettingsByUid.keys.filter { it > 0 }
        if (addresses.isEmpty() || uids.isEmpty()) {
            mapUidIPFilters = emptyMap()
            return
        }

        val newFilters = mutableMapOf<IPKey, MutableMap<InetAddress, IPRule>>()
        val time = System.currentTimeMillis()

        for (address in addresses) {
            val version = if (address is Inet4Address) 4 else 6

            for (uid in uids) {
                for (protocol in FILTER_PROTOCOLS) {
                    val key = IPKey(version, protocol, 0, uid)
                    newFilters.getOrPut(key) { mutableMapOf() }[address] =
                        IPRule(key, address.toString(), true, time, FILTER_TTL_MS)
                }
            }
        }

        mapUidIPFilters = newFilters
    }

    override fun isAddressAllowed(packet: Packet): Allowed? {
        analyzedCount.incrementAndGet()

        val allowed = try {
            checkPacketAllowed(
                packet.version, packet.protocol, packet.dport, packet.daddr, packet.uid
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to evaluate packet", e)
            false
        }
        packet.allowed = allowed

        if (allowed) {
            allowedCount.incrementAndGet()
        } else {
            blockedCount.incrementAndGet()
        }

        return if (allowed) Allowed() else null
    }

    override fun accountUsage(usage: Usage) {
        try {
            val bytes = usage.Sent + usage.Received
            if (bytes <= 0 || usage.Uid <= 0) {
                return
            }

            val packages = packagesByUid.computeIfAbsent(usage.Uid) { uid ->
                getApplicationPackages(uid)
            }
            packages.forEach { packageName ->
                pendingUsage
                    .computeIfAbsent(packageName) { AtomicLong(0) }
                    .addAndGet(bytes)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to account usage", e)
        }
    }

    /**
     * Android keeps a single VPN session: when another app connects its VPN, or the user disconnects
     * ours from the system panel, the framework deactivates our interface and calls this. It does NOT
     * close our tun descriptor, so no read error ever reaches the native loop and `nativeExit` is
     * never called - this callback is the only notice we get. The default implementation just calls
     * stopSelf(), which used to leave isFirewallOn persisted as true while nothing was running, so
     * the screen kept showing the device as protected.
     */
    override fun onRevoke() {
        val establishedAt = tunnelEstablishedAt
        val age = SystemClock.elapsedRealtime() - establishedAt

        if (establishedAt == 0L) {
            // No tunnel of ours exists: stopping here would abort a start that is in progress.
            Log.w(TAG, "Ignoring onRevoke: no VPN session of ours is established")
            return
        }
        if (age < REVOKE_SETTLE_MS) {
            Log.w(TAG, "Ignoring onRevoke ${age}ms after our own establish(): stale dispatch")
            return
        }

        Log.w(TAG, "VPN access revoked by the system ${age}ms after establish()")
        serviceScope.launch {
            try {
                if (tunnelEstablishedAt != establishedAt) {
                    // A newer tunnel took over while this was queued; switching it off would turn
                    // the toggle against itself, so leave the state alone.
                    Log.w(TAG, "Ignoring stale revoke for session $establishedAt")
                    return@launch
                }
                updateLastFirewallConnectionStateUseCase.updateLastFirewallConnectionState(false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed to persist revoked state", e)
            }
        }
        // Deliberately not calling super.onRevoke(): its only job is stopSelf(), and the firewall
        // state collector in onCreate already performs the full stop (stopVpn, notification,
        // stopForeground, stopSelf) as soon as the flag turns false. Stopping unconditionally here
        // could kill a tunnel the user just started from the toggle.
    }

    override fun nativeExit(reason: String?) {
        Log.w(TAG, "Native exit reason=$reason")
        serviceScope.launch {
            try {
                updateLastFirewallConnectionStateUseCase.updateLastFirewallConnectionState(false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed to persist native-exit state", e)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveUidByPackage(packageName: String): Int =
        uidByPackage.computeIfAbsent(packageName) { name ->
            try {
                val applicationInfo =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        packageManager.getApplicationInfo(
                            name,
                            PackageManager.ApplicationInfoFlags.of(0)
                        )
                    } else {
                        packageManager.getApplicationInfo(name, 0)
                    }
                applicationInfo.uid
            } catch (_: Exception) {
                -1
            }
        }

    private fun resolveAppByUid(uid: Int): AppInformationModel? {
        if (uid <= 0) {
            return null
        }
        val packages = packagesByUid.computeIfAbsent(uid) { getApplicationPackages(it) }
        return packages.firstNotNullOfOrNull { appSettingsByPackage[it] }
    }

    private fun checkPacketAllowed(
        version: Int, protocol: Int, dport: Int, daddr: String, uid: Int
    ): Boolean {
        if (uid == Process.myUid()) {
            return true
        }

        val app = appSettingsByUid[uid] ?: resolveAppByUid(uid)

        if (uid < 2000 && app == null) {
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
            val filters = mapUidIPFilters
            val ipRule = filters[IPKey(version, protocol, dport, uid)]
                ?.get(destinationAddress)
                ?: if (dport != 0) {
                    filters[IPKey(version, protocol, 0, uid)]?.get(destinationAddress)
                } else {
                    null
                }
            if (ipRule != null && !ipRule.isExpired()) {
                return !ipRule.isBlocked()
            }
        }

        if (app == null) {
            return false
        }

        return isAppAllowedOnCurrentNetwork(app, currentNetworkState())
    }

    private class IPKey(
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

    private fun startVpn() {
        synchronized(tunnelLifecycleLock) {
            startVpnLocked()
        }
    }

    private fun startVpnLocked() {
        if (!isNativeLoaded() || jniContext == 0L) {
            return
        }
        val alreadyRunning = synchronized(tunnelStateLock) { tunnelThread != null }
        if (alreadyRunning) {
            return
        }

        val builder = newVpnBuilder()
            .setSession("My Firewall")
            .addAddress("10.0.0.2", 32)
            .addAddress("fd00:1:fd00:1:fd00:1:fd00:1", 128)
            .addRoute("0.0.0.0", 0)
            .addRoute("2000::", 3)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(isMeteredNetwork())
        }

        for (dns in getDnsServers()) {
            builder.addDnsServer(dns)
        }

        builder.setMtu(jni_get_mtu())

        try {
            builder.addDisallowedApplication(packageName)
        } catch (e: PackageManager.NameNotFoundException) {
            Log.e(TAG, "Disallowed application error", e)
        }

        val tun = builder.establish() ?: return

        synchronized(jniLock) {
            if (jniContext == 0L) {
                tun.close()
                return
            }
            val context = jniContext
            vpnInterface = tun
            tunnelEstablishedAt = SystemClock.elapsedRealtime()
            resetTrafficStatistics()
            trafficBaseline = jni_get_traffic(context)
            startMaintenanceLoop()

            prepareUidIPFilters()

            Log.i(TAG, "Starting tunnel thread context=$context")
            jni_start(context, Log.WARN)

            val tunFd = tun.fd
            val thread = Thread {
                Log.i(TAG, "Running tunnel context=$context")
                try {
                    jni_run(context, tunFd, false, 3)
                } catch (e: Exception) {
                    Log.e(TAG, "Tunnel thread failed", e)
                }
                Log.i(TAG, "Tunnel exited")
                synchronized(tunnelStateLock) {
                    if (tunnelThread === Thread.currentThread()) {
                        tunnelThread = null
                    }
                }
            }
            synchronized(tunnelStateLock) {
                tunnelThread = thread
                thread.start()
            }
        }

        Log.d(TAG, "VPN started")
    }

    private fun stopNativeTunnel() {
        val thread: Thread?
        synchronized(tunnelStateLock) {
            thread = tunnelThread
            tunnelThread = null
        }
        if (thread == null) {
            return
        }

        Log.i(TAG, "Stopping tunnel thread")

        synchronized(jniLock) {
            if (jniContext != 0L) {
                jni_stop(jniContext)
            }
        }

        var interrupted = false
        while (thread.isAlive) {
            try {
                thread.join()
            } catch (_: InterruptedException) {
                interrupted = true
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt()
        }

        synchronized(jniLock) {
            if (jniContext != 0L) {
                jni_clear(jniContext)
            }
        }

        Log.i(TAG, "Stopped tunnel thread")
    }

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

    private fun startMaintenanceLoop() {
        maintenanceJob?.cancel()
        lastNotificationText = null

        maintenanceJob = serviceScope.launch {
            var idlePolls = 0

            while (isActive) {
                var changed = false

                try {
                    val traffic = pollLiveTraffic()
                    firewallTrafficObserver.lastTrafficValueSate.value = traffic
                    flushPendingUsage()

                    val text = buildTrafficNotificationText(traffic)
                    changed = text != lastNotificationText
                    if (changed) {
                        postTrafficNotification(text)
                        lastNotificationText = text
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Maintenance iteration failed", e)
                }

                idlePolls = if (changed) 0 else idlePolls + 1
                val pollDelayMs = if (idlePolls >= IDLE_POLLS_BEFORE_BACKOFF) {
                    IDLE_POLL_MS
                } else {
                    ACTIVE_POLL_MS
                }
                delay(pollDelayMs)
            }
        }
    }

    private suspend fun flushPendingUsage() {
        usageFlushMutex.withLock {
            if (pendingUsage.isEmpty()) {
                return@withLock
            }

            for ((packageName, counter) in pendingUsage) {
                val bytes = counter.get()
                if (bytes <= 0) {
                    continue
                }
                try {
                    updateDeviceApplicationUseCase.updateInternetUsageAfterFirewall(
                        packageName,
                        bytes
                    )
                    counter.addAndGet(-bytes)
                    if (counter.get() == 0L) {
                        pendingUsage.remove(packageName, counter)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Usage flush failed for $packageName", e)
                }
            }
        }
    }
    private fun pollLiveTraffic(): Long {
        synchronized(jniLock) {
            val context = jniContext
            if (context != 0L) {
                val liveTraffic = LiveTrafficCalculator.liveTraffic(
                    currentCounter = jni_get_traffic(context),
                    baseline = trafficBaseline
                )
                totalBytes.set(liveTraffic)
            }
        }
        return totalBytes.get()
    }

    @SuppressLint("MissingPermission")
    private fun postTrafficNotification(text: String) {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_logo)
            .setContentTitle("Firewall Active")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .addAction(android.R.drawable.ic_lock_lock, "Stop", stopPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification update denied", e)
        }
    }

    private fun resetTrafficStatistics() {

        analyzedCount.set(0)
        allowedCount.set(0)
        blockedCount.set(0)
        totalBytes.set(0)
    }

    private fun buildTrafficNotificationText(bytes: Long): String {
        return """
            Analyzed: ${analyzedCount.get()} checks
            Allowed: ${allowedCount.get()} checks
            Blocked: ${blockedCount.get()} checks
            Traffic: ${bytes.formatBytes()}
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


    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        // Answer every start - including the Stop action - with the promised startForeground()
        // before anything can stop the service again; otherwise a fast ON/OFF leaves the
        // startForegroundService() obligation unsatisfied and the system throws RemoteServiceException.
        try {
            startNotification()
        } catch (e: Exception) {
            Log.e(TAG, "Error starting foreground notification", e)
        }

        if (intent?.action == ACTION_STOP_VPN) {
            serviceScope.launch {
                try {
                    updateLastFirewallConnectionStateUseCase
                        .updateLastFirewallConnectionState(false)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to persist stopped state", e)
                }
                stopVpn()
                stopNotification()
                stopForeground(STOP_FOREGROUND_REMOVE)
            }
            return START_NOT_STICKY
        }

        return START_NOT_STICKY
    }

    private fun stopVpn() {
        synchronized(tunnelLifecycleLock) {
            stopVpnLocked()
        }
    }

    private fun stopVpnLocked() {
        Log.d(TAG, "Stopping VPN...")

        maintenanceJob?.cancel()
        maintenanceJob = null

        stopNativeTunnel()

        try {
            runBlocking(Dispatchers.IO) {
                flushPendingUsage()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Final usage flush failed", e)
        }

        vpnInterface?.let { vpn ->
            try {
                vpn.close()
            } catch (e: Exception) {
                Log.e(TAG, "Error closing VPN interface", e)
            }
        }

        vpnInterface = null
        tunnelEstablishedAt = 0L
        trafficBaseline = 0L
        totalBytes.set(0L)
        firewallTrafficObserver.lastTrafficValueSate.value = 0L

        mapUidIPFilters = emptyMap()
    }

    private fun stopNotification() {
        val notificationManager =
            getSystemService(NOTIFICATION_SERVICE) as NotificationManager

        notificationManager.cancel(NOTIFICATION_ID)
    }

    override fun onDestroy() {
        unregisterNetworkStateCallback()
        serviceScope.cancel()
        stopVpn()
        destroyJniContext()
        stopNotification()
        super.onDestroy()
    }

    private fun startNotification() {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !notificationChannelCreated) {
            notificationChannelCreated = true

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
            .addAction(android.R.drawable.ic_lock_lock, "Stop", stopPendingIntent)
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



