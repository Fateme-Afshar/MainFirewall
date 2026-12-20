package com.amnpardaz.firewall.features.managing_device_apps.data.broadcastReceiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.domain.usecase.AddNewDeviceApplicationUseCase
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Creating a suitable useCase and use it for updating db
 */
@AndroidEntryPoint
class InstallingApplicationBroadcastReceiver : BroadcastReceiver() {

    @Inject
    lateinit var addNewDeviceApplicationUseCase: AddNewDeviceApplicationUseCase

    override fun onReceive(context: Context, intent: Intent) {
        val packageManager = context.packageManager
        if (intent.action != Intent.ACTION_PACKAGE_ADDED) return
        val packageName = intent.data?.schemeSpecificPart
            ?: return

        val isReplacing = intent.getBooleanExtra(
            Intent.EXTRA_REPLACING,
            false
        )

        if (isReplacing) return

        val pendingResult = goAsync()
        val appInfo = packageManager.getApplicationInfo(packageName, 0)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                addNewDeviceApplicationUseCase.addNewDeviceApplication(
                    AppInformationModel(
                        packageName = appInfo.packageName,
                        totalInternetUsage = 0,
                        mobileDataAllowed = true,
                        wifiAllowed = true,
                        internetUsageAfterFirewall = 0,
                        appName = appInfo.name,
                        uid = appInfo.uid
                    )
                )
            } catch (e: Exception) {
                Log.e(
                    "AppInstallReceiver",
                    "Failed to process installed app: $packageName",
                    e
                )
            } finally {
                pendingResult.finish()
            }
        }
    }
}
