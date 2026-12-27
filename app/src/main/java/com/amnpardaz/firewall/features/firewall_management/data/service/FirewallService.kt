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
import android.system.OsConstants
import android.util.Log
import androidx.annotation.RequiresPermission
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.amnpardaz.firewall.R
import com.amnpardaz.firewall.core.data.observers.IpListObserver
import com.amnpardaz.firewall.core.domain.model.NetworkType
import com.amnpardaz.firewall.core.domain.usecase.GetIpListUseCase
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

    private var appNetworkSettings =
        emptyMap<String, AppInformationModel>()

    private val pendingUsage =
        ConcurrentHashMap<String, AtomicLong>()

    override fun onCreate() {
        super.onCreate()
        startNotification()

        serviceScope.launch {
            ipListUseCase.ipList().collect { ipList ->
                blockedIps = ipList.toSet()
                updateRoutes()
            }
        }

        serviceScope.launch {
            getAllApplicationInformationListUseCase.getAllApps().collect { appList ->
                appNetworkSettings = appList.associateBy { item -> item.packageName }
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

    private fun isAppAllowedOnCurrentNetwork(
        targetPackageName: String,
        currentNetworkType: NetworkType
    ): Boolean {
        if (targetPackageName.isEmpty()) return true
        val app = appNetworkSettings[targetPackageName] ?: return true

        return when (currentNetworkType) {
            NetworkType.wifi -> app.wifiAllowed
            NetworkType.mobileData -> app.mobileDataAllowed
            NetworkType.none -> false
            NetworkType.both -> true
        }
    }

    private fun updateRoutes() {
        if (vpnInterface == null) return

        val builder = Builder()
            .setSession("My Firewall")
            .setMtu(1500)
            .addAddress("10.0.0.2", 32)
           // .addRoute("0.0.0.0", 0)

        blockedIps.forEach { ip ->
            if (ip != "0.0.0.0")
                builder.addRoute(ip, 32)
        }

        val tun = builder.establish() ?: return

        try {
            vpnInterface?.close()
        } catch (_: Exception) {}

        vpnInterface = tun
    }

    private fun startVpn() {
        if (vpnInterface != null) return

        val builder = Builder()
            .setSession("My Firewall")
            .setMtu(1500)
            .addAddress("10.0.0.2", 32)
            .addAddress("fd00::2", 128)
            //.addRoute("0.0.0.0", 0)

        blockedIps.forEach { ip ->
            if (ip != "0.0.0.0")
                builder.addRoute(ip, 32)
        }
        val tun = builder.establish() ?: return
        val forwarder = PacketForwarder(
            vpnService = this,
            tunFd = tun.fileDescriptor,
            vpnAddress = InetAddress.getByName("10.0.0.2")
        )
        this.packetForwarder = forwarder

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

                    // Ignore incoming reply packets delivered to VPN interface to prevent infinite loop
                    if (info.destinationIp == "10.0.0.2" || info.destinationIp == "fd00::2") {
                        continue
                    }

                    // 1. Identify application
                    val uid = getApplicationUid(info)

                    if (uid != -1) {
                        val packageNames = getApplicationPackages(uid)

                        packageNames.forEach { item ->
                            pendingUsage
                                .computeIfAbsent(item) { AtomicLong(0) }
                                .addAndGet(length.toLong())
                        }

                        // Check application network permission
                        val targetPackage = packageNames.firstOrNull() ?: ""
                        val isAllowedOnNetwork =
                            isAppAllowedOnCurrentNetwork(targetPackage, getCurrentNetworkType())

                        if (!isAllowedOnNetwork) {
                            blockedCount.incrementAndGet()
                            continue
                        }
                    }

                    // 2. Check IP blocking rules
                    val isBlocked = info.destinationIp in blockedIps

                    if (isBlocked) {
                        blockedCount.incrementAndGet()
                        Log.d(TAG, "BLOCKED IP: ${info.destinationIp}")
                        continue
                    }

                    // 3. Traffic is allowed
                    allowedCount.incrementAndGet()
                    if (version == 4) {
                        forwarder.forwardIpv4Packet(packet, length)
                    } else {
                        forwarder.forwardIpv6Packet(packet, length)
                    }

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
            getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager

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
        blockedIps = emptySet()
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
