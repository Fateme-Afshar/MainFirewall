package com.amnpardaz.firewall.features.home.data.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import com.amnpardaz.firewall.features.managing_device_apps.presentation.app_list.formatBytes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream

class FirewallVpnService : VpnService() {
    val builder = Builder()
    val channelId = "firewall_channel"
    private var vpnInterface: ParcelFileDescriptor? = null

    companion object {
        const val ACTION_UPDATE_APPS = "com.amnpardaz.firewall.ACTION_UPDATE_APPS"
        const val EXTRA_PACKAGES = "com.amnpardaz.firewall.EXTRA_PACKAGES"
        const val ACTION_STOP_VPN = "com.amnpardaz.firewall.ACTION_STOP_VPN"
        const val ACTION_START_VPN = "com.amnpardaz.firewall.ACTION_START_VPN"
    }


    private fun startVpn() {
        try {
            if (vpnInterface != null) return
            builder
                .setSession("My Firewall")
                .addAddress("8.8.8.8", 32)
                .addRoute("0.0.0.0", 0)

        } catch (e: Exception) {
            e.toString()
        }
        vpnInterface = builder.establish()

        if (vpnInterface != null) {


            vpnInterface?.let { descriptor ->
                CoroutineScope(Dispatchers.IO).launch {
                   try {
                       val input = FileInputStream(descriptor.fileDescriptor)
                       val packet = ByteArray(32767)

                       while (isActive) {
                           val length = input.read(packet)

                           if (length > 0) {
                               Log.d(
                                   "Firewall",
                                   "Packet detected: $length bytes"
                               )
                               updateNotification(length.toLong())
                           }
                       }
                   }catch (e: Exception){
                       e.toString()
                   }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {

        when (intent?.action) {
            ACTION_UPDATE_APPS -> {
                val packageName = intent.getStringArrayListExtra(EXTRA_PACKAGES)
                builder.addDisallowedApplication(packageName.toString())
            }

            ACTION_STOP_VPN -> {
                val notificationManager =
                    getSystemService(NotificationManager::class.java)

                notificationManager.cancel(1)
                notificationManager.cancelAll()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()

                vpnInterface?.close()
                vpnInterface = null
            }

            ACTION_START_VPN -> {
                startNotification()

                startVpn()
            }
        }

        return START_NOT_STICKY
    }

    private fun updateNotification(downloadBytes: Long) {

        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
            .setContentTitle("Firewall Active")
            .setContentText("Downloaded: ${formatBytes(downloadBytes)}")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .build()

        val notificationManager =
            getSystemService(NotificationManager::class.java)

        notificationManager.notify(1, notification)
    }


    private fun startNotification() {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

            val channel = NotificationChannel(
                channelId,
                "Firewall Service",
                NotificationManager.IMPORTANCE_LOW
            )

            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)

        }

        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

            Notification.Builder(this, channelId)

        } else {

            @Suppress("DEPRECATION")
            Notification.Builder(this)

        }.setContentTitle("Firewall Active")
            .setContentText("Firewall service is running")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .build()

        startForeground(1, notification)
    }

    override fun onDestroy() {

        super.onDestroy()
    }
}