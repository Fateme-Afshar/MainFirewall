package com.amnpardaz.firewall.features.firewall_management.data.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.OsConstants
import android.util.Log
import androidx.annotation.RequiresPermission
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.amnpardaz.firewall.R
import com.amnpardaz.firewall.core.domain.model.NetworkType
import com.amnpardaz.firewall.core.domain.usecase.GetNetworkTypeUseCase
import com.amnpardaz.firewall.features.firewall_management.data.observer.FirewallTrafficObserver
import com.amnpardaz.firewall.features.firewall_management.data.packetForwarder.PacketForwarder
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
    private var usageUpdaterJob: Job? = null
    private var packetForwarder: PacketForwarder? = null

    @Volatile
    private var restrictedPackages: Set<String> = emptySet()

    @Inject
    lateinit var firewallTrafficObserver: FirewallTrafficObserver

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

    private var appNetworkSettings =
        emptyMap<String, AppInformationModel>()

    private var globalNetworkType: NetworkType = NetworkType.both

    private val pendingUsage =
        ConcurrentHashMap<String, AtomicLong>()

    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onCreate() {
        super.onCreate()
        startNotification()
        registerNetworkCallback()

        serviceScope.launch {
            getNetworkTypeUseCase.networkType().collect { type ->
                globalNetworkType = type
                updateRoutes()
            }
        }

        serviceScope.launch {
            getAllApplicationInformationListUseCase.getAllApps().collect { appList ->
                appNetworkSettings = appList.associateBy { item -> item.packageName }
                updateRoutes()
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

    private fun registerNetworkCallback() {
        val connectivityManager = getSystemService(CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities
            ) {
                super.onCapabilitiesChanged(network, networkCapabilities)
                serviceScope.launch {
                    updateRoutes()
                }
            }

            override fun onLost(network: Network) {
                super.onLost(network)
                serviceScope.launch {
                    updateRoutes()
                }
            }
        }
        networkCallback = callback
        try {
            connectivityManager.registerDefaultNetworkCallback(callback)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to register network callback", e)
        }
    }

    private fun unregisterNetworkCallback() {
        networkCallback?.let { callback ->
            val connectivityManager = getSystemService(CONNECTIVITY_SERVICE) as? ConnectivityManager
            try {
                connectivityManager?.unregisterNetworkCallback(callback)
            } catch (_: Exception) {}
        }
        networkCallback = null
    }

    @Synchronized
    private fun updateRoutes() {
        if (vpnInterface == null) return

        val newTun = buildVpnInterface() ?: return

        try {
            vpnInterface?.close()
        } catch (_: Exception) {}

        vpnInterface = newTun
    }

    private fun buildVpnInterface(): ParcelFileDescriptor? {
        val currentPhysicalNetwork = getCurrentNetworkType()
        val effectiveNetworkMode = if (globalNetworkType == NetworkType.both) {
            currentPhysicalNetwork
        } else {
            globalNetworkType
        }

        val builder = Builder()
            .setSession("Firewall Protection")
            .setMtu(1500)
            .addAddress("10.0.0.2", 32)
            .addAddress("fd00::2", 128)
            .addRoute("0.0.0.0", 0)
            .addRoute("::", 0)

        val newRestrictedSet = mutableSetOf<String>()

        appNetworkSettings.values.forEach { app ->
            val isAllowed = when (effectiveNetworkMode) {
                NetworkType.wifi -> app.wifiAllowed
                NetworkType.mobileData -> app.mobileDataAllowed
                NetworkType.both -> app.wifiAllowed && app.mobileDataAllowed
                NetworkType.none -> false
            }

            if (!isAllowed) {
                try {
                    builder.addAllowedApplication(app.packageName)
                    newRestrictedSet.add(app.packageName)
                } catch (e: Exception) {
                    Log.w(TAG, "Cannot restrict ${app.packageName}: ${e.message}")
                }
            } else {
                try {
                    builder.addDisallowedApplication(app.packageName)
                } catch (e: Exception) {
                    Log.w(TAG, "Cannot allow ${app.packageName}: ${e.message}")
                }
            }
        }

        // Always exclude firewall application itself to prevent loops
        try {
            builder.addDisallowedApplication(packageName)
        } catch (_: Exception) {}

        restrictedPackages = newRestrictedSet
        Log.d(TAG, "VPN Interface built: ${newRestrictedSet.size} apps restricted on mode $effectiveNetworkMode")

        return try {
            builder.establish()
        } catch (e: Exception) {
            Log.e(TAG, "Error establishing VPN interface", e)
            null
        }
    }

    private fun startVpn() {
        if (vpnInterface != null) return

        val tun = buildVpnInterface() ?: return
        try {
            val forwarder = PacketForwarder(
                vpnService = this,
                tunFd = tun.fileDescriptor,
                vpnAddress = InetAddress.getByName("10.0.0.2")
            )
            this.packetForwarder = forwarder
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize PacketForwarder", e)
        }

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
                    blockedCount.incrementAndGet()
                    totalBytes.addAndGet(length.toLong())

                    val version = (packet[0].toInt() ushr 4) and 0x0F

                    val info = when (version) {
                        4 -> IPv4PacketParser.parse(packet, length)
                        6 -> IPv6PacketParser.parse(packet, length)
                        else -> null
                    } ?: continue

                    // Ignore incoming reply packets
                    if (info.destinationIp == "10.0.0.2" || info.destinationIp == "fd00::2") {
                        continue
                    }

                    // Identify application for traffic statistics
                    val uid = getApplicationUid(info)
                    val packageNames = if (uid != -1) {
                        getApplicationPackages(uid)
                    } else {
                        restrictedPackages.toList()
                    }

                    packageNames.forEach { item ->
                        pendingUsage
                            .computeIfAbsent(item) { AtomicLong(0) }
                            .addAndGet(length.toLong())
                    }

                    // Packets in TUN belong to restricted apps -> DROP THEM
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
                } catch (_: Exception) {}
            }
        }

        Log.d(TAG, "VPN started successfully")
    }

    private fun startUsageUpdater() {
        usageUpdaterJob?.cancel()
        usageUpdaterJob = serviceScope.launch {
            while (isActive) {
                delay(5000.milliseconds)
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
            }
        }
    }

    @RequiresPermission(Manifest.permission.ACCESS_NETWORK_STATE)
    private fun getCurrentNetworkType(): NetworkType {
        val connectivityManager =
            getSystemService(CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return NetworkType.none

        val network = connectivityManager.activeNetwork
            ?: return NetworkType.none

        val capabilities =
            connectivityManager.getNetworkCapabilities(network)
                ?: return NetworkType.none

        return when {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ->
                NetworkType.wifi

            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ->
                NetworkType.mobileData

            else -> NetworkType.none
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
        if (info.sourcePort <= 0 || info.destinationPort <= 0) {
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
                ) ?: return -1

                val isIpv6 = info.sourceIp.contains(":")
                val wildcardIp = if (isIpv6) "::" else "0.0.0.0"

                val endpointsToTry = listOf(
                    info.sourceIp to info.destinationIp,
                    wildcardIp to info.destinationIp,
                    "127.0.0.1" to info.destinationIp
                )

                for ((localIp, remoteIp) in endpointsToTry) {
                    try {
                        val localAddr = InetAddress.getByName(localIp)
                        val remoteAddr = InetAddress.getByName(remoteIp)

                        val localSocket = InetSocketAddress(localAddr, info.sourcePort)
                        val remoteSocket = InetSocketAddress(remoteAddr, info.destinationPort)

                        var uid = connectivityManager.getConnectionOwnerUid(protocol, localSocket, remoteSocket)
                        if (uid != -1) return uid

                        // Try swapped endpoints for incoming packets
                        uid = connectivityManager.getConnectionOwnerUid(protocol, remoteSocket, localSocket)
                        if (uid != -1) return uid
                    } catch (_: Exception) {}
                }
                -1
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
            return START_NOT_STICKY
        }

        try {
            startNotification()
        } catch (e: Exception) {
            Log.e(TAG, "Error starting foreground notification", e)
        }

        return START_NOT_STICKY
    }

    override fun onRevoke() {
        serviceScope.launch {
            updateLastFirewallConnectionStateUseCase.updateLastFirewallConnectionState(false)
        }
        stopVpn()
        stopNotification()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        super.onRevoke()
    }

    private fun stopVpn() {
        Log.d(TAG, "Stopping VPN...")

        unregisterNetworkCallback()

        packetForwarder?.close()
        packetForwarder = null

        notificationJob?.cancel()
        notificationJob = null

        packetJob?.cancel()
        packetJob = null

        usageUpdaterJob?.cancel()
        usageUpdaterJob = null

        vpnInterface?.let { vpn ->
            try {
                vpn.close()
                Log.d(TAG, "VPN interface closed")
            } catch (e: Exception) {
                Log.e(TAG, "Error closing VPN interface", e)
            }
        }

        vpnInterface = null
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
