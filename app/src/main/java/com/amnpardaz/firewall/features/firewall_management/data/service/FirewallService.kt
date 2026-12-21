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
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.amnpardaz.firewall.R
import com.amnpardaz.firewall.core.data.observers.IpListObserver
import com.amnpardaz.firewall.core.domain.usecase.GetIpListUseCase
import com.amnpardaz.firewall.features.firewall_management.data.observer.FirewallTrafficObserver
import com.amnpardaz.firewall.features.firewall_management.data.parser.IPv4PacketParser
import com.amnpardaz.firewall.features.firewall_management.data.utils.formatKB
import com.amnpardaz.firewall.features.firewall_management.domain.model.PacketInfo
import com.amnpardaz.firewall.features.firewall_management.domain.usecases.LastFirewallConnectionStateUseCase
import com.amnpardaz.firewall.features.firewall_management.domain.usecases.UpdateLastFirewallConnectionStateUseCase
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.FileInputStream
import java.io.IOException
import java.net.InetSocketAddress
import javax.inject.Inject


@AndroidEntryPoint
class FirewallVpnService : VpnService() {
    private val ipListServiceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val firewallServiceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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

    override fun onCreate() {
        super.onCreate()
        ipListServiceScope.launch {
            ipListUseCase.ipList().collect { ipList ->
                blockedIps = ipList.toSet()
                updateRoutes()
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

    private var blockedCount = 0L
    private var analyzedCount = 0L

    private suspend fun updateRoutes() {

        val builder = Builder()
            .setSession("My Firewall")
            .setMtu(1500)
            .addAddress("10.0.0.2", 32)

        blockedIps.forEach { ip ->
            if (isValidIPv4(ip)) {
                builder.addRoute(ip, 32)
            } else {
                Log.w(TAG, "Invalid IP address: $ip")
            }
        }

        // Establish new VPN interface with updated routes
        val newTun = builder.establish() ?: return

        // Stop previous packet reader
        packetJob?.cancelAndJoin()

        // Close previous interface
        vpnInterface?.close()

        // Replace interface
        vpnInterface = newTun

        // Reset packet reader
        blockedCount = 0
        analyzedCount = 0
        startNotificationUpdates()
        // Start reading packets on new interface
        startPacketReader(newTun)

    }

    private fun startPacketReader(tun: ParcelFileDescriptor) {

        packetJob = serviceScope.launch {

            val input = FileInputStream(tun.fileDescriptor)
            val packet = ByteArray(32767)

            try {
                while (isActive) {

                    val length = input.read(packet)

                    if (length <= 0) continue

                    analyzedCount++

                    val info = IPv4PacketParser.parse(
                        packet,
                        length
                    ) ?: continue

                    val isBlocked = rulesMutex.withLock {
                        info.destinationIp in blockedIps
                    }

                    if (isBlocked) {
                        blockedCount++
                        Log.d(TAG, "BLOCKED: ${info.destinationIp}")
                        continue
                    }

                    Log.d(
                        TAG,
                        "ALLOWED: ${info.destinationIp}, Protocol: ${info.protocol}"
                    )
                }

            } catch (e: IOException) {
                if (isActive) {
                    Log.e(TAG, "Packet reader error", e)
                }
            } finally {
                input.close()
            }
        }
    }

    private fun startVpn() {

        vpnInterface = null

        val builder = Builder()
            .setSession("My Firewall")
            .setMtu(1500)
            .addAddress("10.0.0.2", 32)
        //.addRoute("0.0.0.0", 0)

        blockedIps.forEach { ip ->
            if (isValidIPv4(ip)) {
                builder.addRoute(ip, 32)
            } else {
                Log.w(TAG, "Invalid IP address: $ip")
            }
        }

        val tun = builder.establish() ?: return

        vpnInterface = tun
        blockedCount = 0
        analyzedCount = 0

        startNotificationUpdates()

        packetJob = serviceScope.launch {

            val input = FileInputStream(tun.fileDescriptor)
            val packet = ByteArray(32767)

            try {

                while (isActive) {

                    val length = input.read(packet)

                    if (length <= 0) continue

                    analyzedCount++

                    val info = IPv4PacketParser.parse(
                        packet,
                        length
                    ) ?: continue

                    val uid: Int = getApplicationUid(info)
                    val packageNames = getApplicationPackages(uid)
                    packageNames.size

                    val isBlocked = rulesMutex.withLock {
                        info.destinationIp in blockedIps
                    }

                    if (isBlocked) {

                        blockedCount++

                        Log.d(TAG, "BLOCKED: ${info.destinationIp}")

                        continue
                    }

                    Log.d(
                        TAG,
                        "ALLOWED: ${info.destinationIp}, " +
                                "Protocol: ${info.protocol}"
                    )
                }

            } catch (e: IOException) {

                if (isActive) {
                    Log.e(TAG, "Packet reader error", e)
                }

            } finally {
                input.close()
            }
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

    private fun getApplicationUid(info: PacketInfo): Int {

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
    }

    @SuppressLint("MissingPermission")
    private fun startNotificationUpdates() {

        notificationJob?.cancel()

        notificationJob = serviceScope.launch {

            while (isActive) {

                val allowedCount = analyzedCount - blockedCount
                firewallTrafficObserver.lastTrafficValueSate.value = analyzedCount

                val notification = NotificationCompat.Builder(
                    this@FirewallVpnService,
                    CHANNEL_ID
                )
                    .setSmallIcon(R.drawable.ic_logo)
                    .setContentTitle("Firewall Active")
                    .setContentText(
                        "Analyzed: ${analyzedCount.formatKB()} | " +
                                "Allowed: ${allowedCount.formatKB()} | " +
                                "Blocked: ${blockedCount.formatKB()}"
                    )
                    .setStyle(
                        NotificationCompat.BigTextStyle()
                            .bigText(
                                """
            Analyzed: ${analyzedCount.formatKB()}
            Allowed: ${allowedCount.formatKB()}
            Blocked: ${blockedCount.formatKB()}
            """.trimIndent()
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



