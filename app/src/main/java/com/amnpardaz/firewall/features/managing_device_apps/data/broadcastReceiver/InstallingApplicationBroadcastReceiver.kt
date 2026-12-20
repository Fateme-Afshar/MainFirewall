package com.amnpardaz.firewall.features.managing_device_apps.data.broadcastReceiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.amnpardaz.firewall.core.data.observers.NetworkTypeObserver
import com.amnpardaz.firewall.core.domain.model.NetworkType
import com.amnpardaz.firewall.core.domain.usecase.GetNetworkTypeUseCase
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

    @Inject
    lateinit var getNetworkTypeUseCase: GetNetworkTypeUseCase
    lateinit var networkType: NetworkType

    override fun onReceive(context: Context, intent: Intent) {
        val packageManager = context.packageManager
        if (intent.action != Intent.ACTION_PACKAGE_ADDED) return
        val packageName = intent.data?.schemeSpecificPart
            ?: return

        val isReplacing = intent.getBooleanExtra(
            Intent.EXTRA_REPLACING,
            false
        )

        CoroutineScope(Dispatchers.Main).launch {

        }

        if (isReplacing) return

        val pendingResult = goAsync()
        val appInfo = packageManager.getApplicationInfo(packageName, 0)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                getNetworkTypeUseCase.networkType().collect {
                    networkType = it

                    addNewDeviceApplicationUseCase.addNewDeviceApplication(
                        AppInformationModel(
                            packageName = appInfo.packageName,
                            totalInternetUsage = 0,
                            mobileDataAllowed = networkType == NetworkType.mobileData || networkType == NetworkType.both,
                            wifiAllowed = networkType == NetworkType.wifi || networkType == NetworkType.both,
                            internetUsageAfterFirewall = 0,
                            appName = appInfo.name,
                            uid = appInfo.uid
                        )
                    )
                }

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
