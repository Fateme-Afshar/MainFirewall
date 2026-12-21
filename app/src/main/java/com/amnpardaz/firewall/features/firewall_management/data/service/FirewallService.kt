package com.amnpardaz.firewall.features.firewall_management.data.service

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.OsConstants
import android.util.Log
import androidx.core.app.NotificationCompat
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
import com.amnpardaz.firewall.features.managing_device_apps.domain.usecase.UpdateDeviceApplicationUseCase
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.FileInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

@AndroidEntryPoint
class FirewallVpnService : VpnService() {
    private val ipListServiceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val firewallServiceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val updateAppInfoServiceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val analyzedCount = AtomicLong(0)
    private val allowedCount = AtomicLong(0)
    private val blockedCount = AtomicLong(0)
    private val totalBytes = AtomicLong(0)

    companion object {

        const val ACTION_STOP_VPN =
            "com.amnpardaz.firewall.ACTION_STOP_VPN"
        private const val CHANNEL_ID = "firewall_channel"
        private const val NOTIFICATION_ID = 1
        private const val TAG = "Firewall"
    }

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


    override fun onCreate() {
        super.onCreate()
        ipListServiceScope.launch {
            ipListUseCase.ipList().collect { ipList ->
                blockedIps = ipList.toSet()
                //updateRoutes()
            }
        }
        firewallServiceScope.launch {
            lastFirewallConnectionStateUseCase.isFirewallConnected().collect { isConnected ->
                if (isConnected) {
                    startNotification()
                    startVpn()
                } else {
                    stopVpn()
                    stopNotification()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                }
            }
        }
    }

    private var vpnInterface: ParcelFileDescriptor? = null

    private var packetJob: Job? = null
    private var notificationJob: Job? = null

    private val serviceScope =
        CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val rulesMutex = Mutex()

    @Volatile
    private var blockedIps: Set<String> = emptySet()

    private fun startVpn() {

        if (vpnInterface != null) return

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
                    val packageNames = getApplicationPackages(uid)

                    updateAppInfoServiceScope.launch(Dispatchers.IO) {
                        packageNames.forEach { item ->
                            updateDeviceApplicationUseCase.updateInternetUsageAfterFirewall(
                                item,
                                length.toLong()
                            )
                        }
                    }

                    val isBlocked = rulesMutex.withLock {
                        info.destinationIp in blockedIps
                    }

                    if (isBlocked) {

                        blockedCount.incrementAndGet()

                        Log.d(
                            FirewallVpnService.TAG,
                            "BLOCKED IP: ${info.destinationIp}"
                        )

                        continue
                    }

                    allowedCount.incrementAndGet()

                    Log.d(
                        FirewallVpnService.Companion.TAG,
                        "ALLOWED: ${info.destinationIp}, " +
                                "Protocol: ${info.protocol}"
                    )
                }

            } catch (e: IOException) {

                if (isActive) {
                    Log.e(FirewallVpnService.Companion.TAG, "Packet reader error", e)
                }

            } catch (e: Exception) {

                if (isActive) {
                    Log.e(FirewallVpnService.Companion.TAG, "VPN processing error", e)
                }

            } finally {

                try {
                    input.close()
                } catch (e: IOException) {
                    Log.e(FirewallVpnService.Companion.TAG, "Error closing packet input", e)
                }
            }
        }

        Log.d(FirewallVpnService.Companion.TAG, "VPN started")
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

    private fun formatBytes(bytes: Long): String {

        return when {
            bytes < 1024 ->
                "$bytes B"

            bytes < 1024 * 1024 ->
                String.format("%.2f KB", bytes / 1024.0)

            bytes < 1024L * 1024L * 1024L ->
                String.format(
                    "%.2f MB",
                    bytes / (1024.0 * 1024.0)
                )

            else ->
                String.format(
                    "%.2f GB",
                    bytes / (1024.0 * 1024.0 * 1024.0)
                )
        }
    }
    /* private suspend fun startVpn() {

         packetJob?.cancel()
         vpnInterface?.close()
         vpnInterface = null


         val currentBlockedIps = rulesMutex.withLock {
             blockedIps.toSet()
         }

         if (currentBlockedIps.isEmpty()) {
             Log.d(TAG, "No blocked IPs configured")
             return
         }

         val tunBuilder = Builder()
             .setSession("My Firewall")
             .setMtu(1500)
             .addAddress("10.0.0.2", 32)

         try {

             currentBlockedIps.forEach { ip ->
                 if (!isValidIPv4(ip)) {
                     Log.w(TAG, "Invalid IP address: $ip")
                     return@forEach
                 }
                 tunBuilder.addRoute(ip, 32)
             }

             val tun = tunBuilder.establish()

             if (tun == null) {
                 Log.e(TAG, "Failed to establish VPN interface")
                 return
             }

             vpnInterface = tun

             blockedCount = 0
             analyzedCount = 0

             startNotificationUpdates()

             packetJob = serviceScope.launch(Dispatchers.IO) {

                 val input = ParcelFileDescriptor.AutoCloseInputStream(tun)
                 val packet = ByteArray(32767)

                 try {

                     while (isActive) {

                         val length = input.read(packet)

                         // End of stream
                         if (length == -1) break

                         // Ignore empty reads
                         if (length == 0) continue

                         analyzedCount++

                         val info = IPv4PacketParser.parse(
                             packet,
                             length
                         ) ?: continue

                         // All packets entering this VPN should match
                         // one of the blocked destination routes.
                         val isBlocked = info.destinationIp in currentBlockedIps

                         if (isBlocked) {

                             blockedCount++

                             Log.d(
                                 TAG,
                                 "BLOCKED: ${info.destinationIp} | " +
                                         "Protocol: ${info.protocol}"
                             )

                             // Drop packet
                             continue
                         }

                         Log.w(
                             TAG,
                             "Unexpected packet in VPN: ${info.destinationIp}"
                         )
                     }

                 } catch (e: IOException) {

                     if (isActive) {
                         Log.e(TAG, "Packet reader error", e)
                     }

                 } finally {

                     try {
                         input.close()
                     } catch (e: IOException) {
                         Log.e(TAG, "Error closing VPN input", e)
                     }

                     if (vpnInterface === tun) {
                         vpnInterface = null
                     }

                     Log.d(TAG, "VPN packet reader stopped")
                 }
             }

         } catch (e: Exception) {

             Log.e(TAG, "VPN initialization failed", e)

             vpnInterface?.close()
             vpnInterface = null
         }
     }*/

    private fun isValidIPv4(ip: String): Boolean {
        val parts = ip.split(".")

        if (parts.size != 4) return false

        return parts.all { part ->
            val value = part.toIntOrNull()
            value != null && value in 0..255
        }
    }

    private fun getApplicationPackages(uid: Int): List<String> {

        if (uid == -1) {
            return emptyList()
        }

        return packageManager.getPackagesForUid(uid)?.toList()
            ?: emptyList()
    }

    /*private fun getApplicationUid(info: PacketInfo): Int {

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return -1
        }

        val cm = getSystemService(
            ConnectivityManager::class.java
        )

        return cm.getConnectionOwnerUid(
            info.protocol,
            InetSocketAddress(info.sourceIp, info.sourcePort),
            InetSocketAddress(info.destinationIp, info.destinationPort)
        )
    }*/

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
            val connectivityManager = getSystemService(
                ConnectivityManager::class.java
            )
            connectivityManager.getConnectionOwnerUid(
                protocol,
                InetSocketAddress(info.sourceIp, info.sourcePort),
                InetSocketAddress(info.destinationIp, info.destinationPort)
            )
        } else {
            -1
        }
    }

    @SuppressLint("MissingPermission")
    private fun startNotificationUpdates() {

        notificationJob?.cancel()

        notificationJob = serviceScope.launch {

            while (isActive) {

                val allowedCount = analyzedCount.get() - blockedCount.get()
                firewallTrafficObserver.lastTrafficValueSate.value = analyzedCount.get()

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

                delay(1000)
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
            firewallServiceScope.launch {
                updateLastFirewallConnectionStateUseCase.updateLastFirewallConnectionState(false)
            }
            vpnInterface?.close()
            stopVpn()
            stopNotification()
            stopForeground(STOP_FOREGROUND_REMOVE)

        }

        return START_NOT_STICKY
    }

    private fun stopVpn() {

        notificationJob?.cancel()
        notificationJob = null

        packetJob?.cancel()
        packetJob = null

        try {
            vpnInterface?.close()
        } catch (e: IOException) {
            Log.e(TAG, "Error closing VPN interface", e)
        }

        vpnInterface = null
        blockedIps = emptySet()

        Log.d(TAG, "VPN stopped")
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
        firewallServiceScope.cancel()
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



