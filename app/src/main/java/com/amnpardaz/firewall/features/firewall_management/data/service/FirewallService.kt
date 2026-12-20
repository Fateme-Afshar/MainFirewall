package com.amnpardaz.firewall.features.firewall_management.data.service

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.amnpardaz.firewall.R
import com.amnpardaz.firewall.core.data.observers.IpListObserver
import com.amnpardaz.firewall.features.firewall_management.data.observer.FirewallTrafficObserver
import com.amnpardaz.firewall.features.firewall_management.data.parser.IPv4PacketParser
import com.amnpardaz.firewall.features.firewall_management.data.utils.formatKB
import com.amnpardaz.firewall.features.firewall_management.domain.usecases.LastFirewallConnectionStateUseCase
import com.amnpardaz.firewall.features.firewall_management.domain.usecases.UpdateBlockedIpsUseCase
import com.amnpardaz.firewall.features.firewall_management.domain.usecases.UpdateLastFirewallConnectionStateUseCase
import com.amnpardaz.firewall.core.domain.usecase.GetIpListUseCase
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
import javax.inject.Inject


@AndroidEntryPoint
class FirewallVpnService : VpnService() {
    private val firewallServiceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {

        const val ACTION_UPDATE_IPS =
            "com.amnpardaz.firewall.ACTION_UPDATE_IPS"

        const val ACTION_START_VPN =
            "com.amnpardaz.firewall.ACTION_START_VPN"

        const val ACTION_STOP_VPN =
            "com.amnpardaz.firewall.ACTION_STOP_VPN"

        const val EXTRA_IPS =
            "com.amnpardaz.firewall.EXTRA_IPS"

        private const val CHANNEL_ID = "firewall_channel"
        private const val NOTIFICATION_ID = 1
        private const val TAG = "Firewall"
    }

    @Inject
    lateinit var firewallTrafficObserver: FirewallTrafficObserver

    @Inject
    lateinit var ipListObserver: IpListObserver

    @Inject
    lateinit var lastFirewallConnectionStateUseCase: LastFirewallConnectionStateUseCase

    @Inject
    lateinit var updateLastFirewallConnectionStateUseCase: UpdateLastFirewallConnectionStateUseCase

    override fun onCreate() {
        super.onCreate()
        firewallServiceScope.launch {
            ipListObserver.ipListValueSate().collect { ipList ->
                blockedIps = ipList.toSet()
                startVpn()
            }
            lastFirewallConnectionStateUseCase.isFirewallConnected().collect { isConnected ->
                if (isConnected) {
                    startVpn()
                    startNotification()
                } else {
                    stopVpn()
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

    private fun startVpn() {

        if (vpnInterface != null) return

        val tunBuilder = Builder()
            .setSession("My Firewall")
            .setMtu(1500)
           // .addAddress("10.0.0.2", 32)
          //  .addRoute("0.0.0.0", 0)

        blockedIps.forEach { ip ->
            tunBuilder.addRoute(ip, 32)
        }

        val tun = tunBuilder.establish() ?: return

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
                                "Blocked: ${blockedCount.formatKB()}}"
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

        when (intent?.action) {

            ACTION_UPDATE_IPS -> {

                val ips = intent.getStringArrayListExtra(EXTRA_IPS)
                    ?: arrayListOf()

                serviceScope.launch {

                    try {
                        rulesMutex.withLock {
                            // updateBlockedIpsUseCase(ips)
                            blockedIps = ips.toSet()
                        }

                        Log.d(TAG, "IP rules updated: ${blockedIps.size}")

                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to update IP rules", e)
                    }
                }
            }

            ACTION_STOP_VPN -> {
                firewallServiceScope.launch {
                    updateLastFirewallConnectionStateUseCase.updateLastFirewallConnectionState(false)
                }
                stopVpn()

                stopForeground(STOP_FOREGROUND_REMOVE)
            }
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

    override fun onDestroy() {

        stopVpn()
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
                .createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Firewall Active")
            .setContentText("Firewall service is running")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setOngoing(true)
            .build()

        startForeground(NOTIFICATION_ID, notification)
    }
}


