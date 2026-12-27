package com.amnpardaz.firewall

import android.app.Application
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.amnpardaz.firewall.features.managing_device_apps.data.broadcastReceiver.ApplicationChangesReceiver
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class FirewallApplication : Application() {
    private lateinit var applicationChangesReceiver: ApplicationChangesReceiver

    override fun onCreate() {
        super.onCreate()
        registerApplicationChangesReceiver()
    }


      private fun registerApplicationChangesReceiver() {

          applicationChangesReceiver = ApplicationChangesReceiver()

        val filter = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
            addDataScheme("package")
        }

        ContextCompat.registerReceiver(
            this,
            applicationChangesReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
    }
}