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
import com.amnpardaz.firewall.core.domain.model.NetworkType
import com.amnpardaz.firewall.core.domain.usecase.GetIpListUseCase
import com.amnpardaz.firewall.core.domain.usecase.GetNetworkTypeUseCase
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
        private const val BLOCK_ALL_IP = "0.0.0.0"
        private const val FILTER_TTL_MS = 604_800_000L // 7 days, NetGard default
        private const val ACTIVE_POLL_MS = 5_000L
        private const val IDLE_POLL_MS = 30_000L
        private const val IDLE_POLLS_BEFORE_BACKOFF = 2
        private const val NETWORK_STATE_MAX_AGE_MS = 2_000L
        // ICMP(1), TCP(6), UDP(17), ICMPv6(58); IPKey normalizes dport to 0
        // for the ICMP protocols.
        private val FILTER_PROTOCOLS = intArrayOf(1, 6, 17, 58)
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

    @Volatile
    private var tunnelThread: Thread? = null

    // Guards tunnelThread transitions (start/stop/thread-exit).
    private val tunnelStateLock = Any()

    // Single periodic maintenance job (traffic poll + usage flush +
    // notification), replacing the former separate 5s usage and
    // notification loops with their own timers.
    private var maintenanceJob: Job? = null

    private val connectivityManager: ConnectivityManager by lazy {
        getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
    }

    // Event-driven network state refresh, NetGard listenNetworkChanges
    // style: the active-network snapshot costs several binder IPCs, so it
    // is re-read only when the default network changes (plus a timed
    // safety refresh, see currentNetworkState).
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

    // Global network-type gate (fixingBugs GetNetworkTypeUseCase, written
    // by the app-list header switches): both = no global restriction;
    // wifi = Wi-Fi enabled for all apps (mobile gated off); mobileData =
    // mobile enabled for all (Wi-Fi gated off); none = all gated off.
    // The header also mirrors these switches into every app's database
    // flags; the gate ANDs with the per-app switch in the decision below
    // so a restrictive global choice always wins while it is set.
    @Volatile
    private var globalNetworkType: NetworkType = NetworkType.both

    // Blocked Settings IPs parsed to addresses once, when the list
    // changes, instead of on every filter rebuild. The "0.0.0.0" wildcard
    // is excluded here; it is handled via blockAllDestinations.
    @Volatile
    private var parsedBlockedIps: Map<String, InetAddress> = emptyMap()

    @Volatile
    private var lastAppsFingerprint: Long? = null

    @Volatile
    private var lastNotificationText: String? = null

    @Volatile
    private var notificationChannelCreated = false

    // uid -> package names; PackageManager lookups are binder IPCs and the
    // mapping cannot change while this service instance lives, so cache
    // both hits and misses (empty list).
    private val packagesByUid = ConcurrentHashMap<Int, List<String>>()

    // Created once and reused by every notification instead of building a
    // new PendingIntent on every notification update.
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
    lateinit var getNetworkTypeUseCase: GetNetworkTypeUseCase

    @Inject
    lateinit var lastFirewallConnectionStateUseCase: LastFirewallConnectionStateUseCase

    @Inject
    lateinit var updateLastFirewallConnectionStateUseCase: UpdateLastFirewallConnectionStateUseCase

    @Inject
    lateinit var updateDeviceApplicationUseCase: UpdateDeviceApplicationUseCase

    @Inject
    lateinit var getAllApplicationInformationListUseCase: GetAllApplicationInformationListUseCase

    // NetGard ServiceSinkhole mapUidAllowed/mapUidKnown are keyed by uid;
    // packet owner is also resolved by uid (getConnectionOwnerUid).
    @Volatile
    private var appSettingsByUid =
        emptyMap<Int, AppInformationModel>()

    // Same settings indexed by package name: fallback lookup path if a
    // stored uid ever fails to match the packet uid (the fixingBugs
    // app-list projection once delivered uid = 0 for every app, which
    // made the uid map miss every packet and block all apps).
    @Volatile
    private var appSettingsByPackage =
        emptyMap<String, AppInformationModel>()

    private val uidByPackage = ConcurrentHashMap<String, Int>()

    // NetGard ServiceSinkhole.mapUidIPFilters: IPKey -> (address -> IPRule)
    @Volatile
    private var mapUidIPFilters: Map<IPKey, Map<InetAddress, IPRule>> =
        emptyMap()

    private val pendingUsage =
        ConcurrentHashMap<String, AtomicLong>()

    // Serializes flushPendingUsage callers (maintenance loop vs. the final
    // flush in stopVpn) so a delta cannot be written twice.
    private val usageFlushMutex = Mutex()

    override fun onCreate() {
        super.onCreate()
        createJniContext()
        registerNetworkStateCallback()
        startNotification()
        serviceScope.launch {
            ipListUseCase.ipList().collect { ipList ->
                val newBlockedIps = ipList.toSet()
                if (newBlockedIps == blockedIps) {
                    return@collect
                }
                blockedIps = newBlockedIps
                blockAllDestinations = newBlockedIps.contains(BLOCK_ALL_IP)
                parsedBlockedIps = parseBlockedIps(newBlockedIps)
                // NetGard keeps the tunnel running and only rebuilds the
                // in-memory filters; the native sessions are rechecked
                // against isAddressAllowed, so the TUN is not re-established.
                prepareUidIPFilters()
            }
        }

        serviceScope.launch {
            getNetworkTypeUseCase.networkType().collect { type ->
                globalNetworkType = type
                // No TUN rebuild needed (fixingBugs called updateRoutes()
                // here): routes are constant and decisions read this value
                // directly; running native sessions are rechecked against
                // isAddressAllowed.
            }
        }

        serviceScope.launch {
            getAllApplicationInformationListUseCase.getAllApps().collect { appList ->
                // Room re-emits the whole list on every row change,
                // including the usage counters flushed by this service.
                // Rebuild the rule maps (and the per-uid IP filters, whose
                // keys are the uids) only when a rule-relevant field
                // actually changed.
                val fingerprint = appsFingerprint(appList)
                if (fingerprint == lastAppsFingerprint) {
                    return@collect
                }
                lastAppsFingerprint = fingerprint
                appSettingsByUid = appList.associateBy { item -> item.uid }
                appSettingsByPackage = appList.associateBy { item -> item.packageName }
                prepareUidIPFilters()
            }
        }

        serviceScope.launch {
            lastFirewallConnectionStateUseCase.isFirewallConnected().collect { isConnected ->
                try {
                    if (isConnected) {
                        startNotification()
                        startVpn()
                    } else {
                        stopVpn()
                        stopNotification()
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // A failed start/stop (e.g. Builder.establish) must not
                    // kill this collector: the firewall would stop reacting
                    // to connection-state changes until the service restarts.
                    Log.e(TAG, "Failed to apply firewall connection state=$isConnected", e)
                }
            }
        }
    }

    // NetGard ServiceSinkhole.getAllowedRules state (Util.isWifiActive /
    // isMeteredNetwork). There is no separate roaming state in this app:
    // roaming traffic runs over mobile data and is governed by the
    // mobile-data switch like any other metered traffic. Packet decisions
    // read the cached snapshot refreshed by networkCallback (see
    // currentNetworkState).
    private data class NetworkState(
        val wifi: Boolean,
        val metered: Boolean,
        val connected: Boolean
    )

    // Fresh snapshot of the active network in a single pass (one
    // activeNetwork + capabilities lookup, instead of repeating them in
    // isWifiActive/isMeteredNetwork for every decision).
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

        // NetGard getAllowedRules: if (wifi && !use_metered) metered = false;
        // Main has no use_metered preference, so that branch always applies.
        val metered = !wifi && isMeteredNetwork()

        return NetworkState(
            wifi = wifi,
            metered = metered,
            connected = true
        )
    }

    // NetGard Util.isMeteredNetwork
    private fun isMeteredNetwork(): Boolean {
        return ConnectivityManagerCompat.isActiveNetworkMetered(connectivityManager)
    }

    // Decisions used to pay several ConnectivityManager binder IPCs each
    // (new sessions plus the native periodic rechecks). The state only
    // changes on network events, so NetGard-style callback refresh plus a
    // timed safety net replaces the per-decision reads.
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
        val state = getNetworkState()
        cachedNetworkState = state
        networkStateRefreshedAtMs = SystemClock.elapsedRealtime()
        return state
    }

    private fun registerNetworkStateCallback() {
        try {
            freshNetworkState()
            connectivityManager.registerDefaultNetworkCallback(networkCallback)
        } catch (e: Exception) {
            // Timed refresh in currentNetworkState still applies.
            Log.w(TAG, "Network callback unavailable; timed refresh fallback", e)
        }
    }

    private fun unregisterNetworkStateCallback() {
        try {
            connectivityManager.unregisterNetworkCallback(networkCallback)
        } catch (_: Exception) {
            // Never registered (registration failed) -- nothing to undo.
        }
    }

    // Sequential fingerprint of the fields that affect firewall decisions
    // (uid/package and the Wi-Fi/mobile switches). Usage counters are
    // excluded on purpose: Room re-emits the app list whenever this
    // service flushes usage, and rebuilding the rule maps and IP filters
    // for those emissions was pure waste. Room emits a stable row order,
    // and if that order ever changed the worst case is one extra rebuild
    // -- the safe direction.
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

    // NetGard ServiceSinkhole.getAllowedRules, per-app form:
    //   boolean blocked = (metered ? rule.other_blocked : rule.wifi_blocked);
    //   if ((!blocked || (screen && last_interactive)) &&
    //           (!metered || !(rule.roaming && roaming)) &&
    //           (!lockdown || rule.lockdown))
    //       listAllowed.add(rule);
    // Main has no screen/lockdown rule fields, so those terms are absent.
    // Roaming is not separate here either: it runs over mobile data, so
    // NetGard's rule.roaming term has no counterpart; on metered networks
    // the mobile-data switch alone decides.
    // Here wifi_blocked == !wifiAllowed and other_blocked == !mobileDataAllowed.
    private fun isAppAllowedOnCurrentNetwork(
        app: AppInformationModel, state: NetworkState
    ): Boolean {
        if (!state.connected) {
            return false
        }

        val perAppAllowed =
            if (state.metered) app.mobileDataAllowed else app.wifiAllowed

        // Global gate from the app-list header switches (see the
        // globalNetworkType field): it only ever restricts further, it
        // never overrides a per-app block into an allow.
        val globalGateAllows = when (globalNetworkType) {
            NetworkType.both -> true
            NetworkType.wifi -> !state.metered
            NetworkType.mobileData -> state.metered
            NetworkType.none -> false
        }

        return perAppAllowed && globalGateAllows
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
    // Parses the Settings IP list once per change. Invalid entries are
    // dropped with a warning instead of being silently skipped on every
    // filter rebuild. The "0.0.0.0" wildcard is not a literal destination
    // (see blockAllDestinations) and is excluded here.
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
        // Register filters under the uids packets actually carry: the
        // stored uid when valid, the PackageManager-resolved uid otherwise.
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

    // Called from native code (NetGard ServiceSinkhole.isAddressAllowed).
    // Returning null makes the native engine drop the packet/session;
    // returning an Allowed lets it forward the traffic. The
    // filter/filter_udp/hosts/forward branches of NetGard method have no
    // counterpart in Main (no such preferences or tables there): in Main
    // the running service always applies the IP filters, then falls back
    // to the per-uid Wi-Fi/mobile decision, exactly like the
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

        // getPackagesForUid is a binder IPC per closed session; the
        // uid -> packages mapping does not change while this service
        // lives, so cache it, including unknown-uid misses.
        val packages = packagesByUid.computeIfAbsent(usage.Uid) { uid ->
            getApplicationPackages(uid)
        }
        packages.forEach { packageName ->
            pendingUsage
                .computeIfAbsent(packageName) { AtomicLong(0) }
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

    // One-time PackageManager resolutions, cached for the lifetime of
    // this service instance; only reached on uid-map misses.
    // (PackageManager.getApplicationUid(String) is absent from the
    // SDK 36 stubs, so the uid comes from ApplicationInfo instead.)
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
        // Allow self (NetGard: packet.uid == Process.myUid())
        if (uid == Process.myUid()) {
            return true
        }

        val app = appSettingsByUid[uid] ?: resolveAppByUid(uid)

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
        if (blockAllDestinations) {
            return false
        }

        // IP filters are checked before the general per-uid decision.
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
            // NetGard: no rules for this uid -> packet.allowed stays false
            return false
        }

        return isAppAllowedOnCurrentNetwork(app, currentNetworkState())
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
            builder.setMetered(isMeteredNetwork())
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
        synchronized(jniLock) {
            trafficBaseline = if (jniContext != 0L) jni_get_traffic(jniContext) else 0
        }
        startMaintenanceLoop()

        // NetGard startNative with filter on: prepare rules, then start
        prepareUidIPFilters()

        Log.i(TAG, "Starting tunnel thread context=$jniContext")
        jni_start(jniContext, Log.WARN)

        val thread = Thread {
            Log.i(TAG, "Running tunnel context=$jniContext")
            // fwd53=false: this app has no port forwarding (NetGard:
            // mapForward.containsKey(53)); rcode=3 is the NetGard default.
            jni_run(jniContext, tun.fd, false, 3)
            Log.i(TAG, "Tunnel exited")
            synchronized(tunnelStateLock) {
                if (tunnelThread === Thread.currentThread()) {
                    tunnelThread = null
                }
            }
        }
        synchronized(tunnelStateLock) {
            tunnelThread = thread
            // Start under the lock so a concurrent stop either claims the
            // thread before it exists or after it is running -- never in
            // between, where join would skip a not-yet-started thread and
            // jni_clear would race the about-to-start jni_run.
            thread.start()
        }

        Log.d(TAG, "VPN started")
    }

    // NetGard ServiceSinkhole.stopNative
    // The tunnel thread is claimed exactly once: concurrent stops (state
    // collector, stop intent, onDestroy) must not both reach jni_clear
    // for the same native context.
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

        jni_stop(jniContext)

        var interrupted = false
        while (thread.isAlive) {
            try {
                thread.join()
            } catch (_: InterruptedException) {
                // jni_clear requires the thread gone; keep joining and
                // restore the interrupt flag afterwards.
                interrupted = true
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt()
        }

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

    // One periodic loop for everything that used to run on two separate
    // 5-second timers (notification updates and usage flushing).
    // While the counters/traffic keep changing it polls every
    // ACTIVE_POLL_MS; once idle it backs off to IDLE_POLL_MS and posts no
    // notification at all when nothing changed, so an idle device is
    // woken far less often. Any failed iteration is logged and the loop
    // continues: previously an exception (Room write, notification
    // SecurityException after permission revocation, ...) silently killed
    // the updater job for the rest of the service lifetime.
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

    // accountUsage reports per-session deltas into pendingUsage; flush
    // them to the database. Only the bytes actually written are subtracted
    // (usage arriving mid-flush is kept for the next round), and a failed
    // write leaves its delta queued instead of losing it.
    private suspend fun flushPendingUsage() {
        // Serialized: the maintenance loop and the final flush in stopVpn
        // must never write the same delta twice (peek-then-subtract is
        // only safe under this lock).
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
    // Reads the native live traffic total (jni_get_traffic, netguard.c).
    // jniLock serializes against destroyJniContext, which holds the same
    // lock in the Java host, so the native context cannot be freed while
    // a poll is reading its session counters.
    private fun pollLiveTraffic(): Long {
        synchronized(jniLock) {
            val context = jniContext
            if (context != 0L) {
                val liveTraffic = jni_get_traffic(context) - trafficBaseline
                totalBytes.set(liveTraffic.coerceAtLeast(0))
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
            // POST_NOTIFICATIONS revoked while the service runs.
            Log.w(TAG, "Notification update denied", e)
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

        if (intent?.action == ACTION_STOP_VPN) {
            // Keep the main thread out of this: every step below can block
            // (tunnel-thread join, database writes). The connection-state
            // collector observes the persisted false and performs the same
            // idempotent cleanup. serviceScope is cancelled in onDestroy,
            // not here, so the state update cannot be cancelled mid-flight
            // (previously the launch raced this cancel and the persisted
            // "connected" flag could survive the stop).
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
                stopSelf()
            }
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

        maintenanceJob?.cancel()
        maintenanceJob = null

        stopNativeTunnel()

        // The tunnel thread is joined, so no new accountUsage deltas can
        // arrive; flush what remains instead of losing it on stop.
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

        // blockedIps / parsedBlockedIps / blockAllDestinations
        // intentionally survive a tunnel stop/start within this service
        // instance: they mirror the persisted Settings list, whose
        // collector stays active until onDestroy and does not re-emit an
        // unchanged value on restart. Only the derived filter map (unused
        // while the engine is stopped) is dropped.
        mapUidIPFilters = emptyMap()
    }

    private fun stopNotification() {
        val notificationManager =
            getSystemService(NOTIFICATION_SERVICE) as NotificationManager

        notificationManager.cancel(NOTIFICATION_ID)
    }

    override fun onDestroy() {

        unregisterNetworkStateCallback()
        stopVpn()
        destroyJniContext()
        stopNotification()
        serviceScope.cancel()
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



