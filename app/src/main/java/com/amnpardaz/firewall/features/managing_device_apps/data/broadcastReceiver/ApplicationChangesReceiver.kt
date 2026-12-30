package com.amnpardaz.firewall.features.managing_device_apps.data.broadcastReceiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import com.amnpardaz.firewall.core.domain.model.NetworkType
import com.amnpardaz.firewall.core.domain.usecase.GetNetworkTypeUseCase
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.domain.usecase.AddNewDeviceApplicationUseCase
import com.amnpardaz.firewall.features.managing_device_apps.domain.usecase.DeleteApplicationUseCase
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class ApplicationChangesReceiver : BroadcastReceiver() {

    @Inject
    lateinit var addNewDeviceApplicationUseCase: AddNewDeviceApplicationUseCase

    @Inject
    lateinit var deleteApplicationUseCase: DeleteApplicationUseCase

    @Inject
    lateinit var getNetworkTypeUseCase: GetNetworkTypeUseCase


    override fun onReceive(context: Context, intent: Intent) {
        val packageName = intent.data?.schemeSpecificPart ?: return
        if (packageName == context.packageName) return
        val isReplacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)

        Log.d(
            "AppChanges",
            "Received action: ${intent.action} for package: $packageName, isReplacing: $isReplacing"
        )


        when (intent.action) {
            Intent.ACTION_PACKAGE_ADDED -> {
                if (isReplacing) return

                val packageManager = context.packageManager
                val appInfo = try {
                    packageManager.getApplicationInfo(packageName, 0)
                } catch (_: PackageManager.NameNotFoundException) {
                    return
                }

                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val currentNetworkType =
                            getNetworkTypeUseCase.networkType().firstOrNull() ?: NetworkType.BOTH
                        val appLabel = packageManager.getApplicationLabel(appInfo).toString()

                        addNewDeviceApplicationUseCase.addNewDeviceApplication(
                            AppInformationModel(
                                packageName = appInfo.packageName,
                                totalInternetUsage = 0,
                                mobileDataAllowed = currentNetworkType == NetworkType.MOBILE_DATA || currentNetworkType == NetworkType.BOTH,
                                wifiAllowed = currentNetworkType == NetworkType.WIFI || currentNetworkType == NetworkType.BOTH,
                                internetUsageAfterFirewall = 0,
                                appName = appLabel,
                                uid = appInfo.uid
                            )
                        )
                        Log.d("AppChanges", "Successfully added installed app to DB: $packageName")
                    } catch (e: Exception) {
                        Log.e("AppChanges", "Failed to add installed app: $packageName", e)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            Intent.ACTION_PACKAGE_REMOVED,
            Intent.ACTION_PACKAGE_FULLY_REMOVED -> {
                if (isReplacing) return

                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        deleteApplicationUseCase.deleteDeviceApplication(packageName)
                        Log.d(
                            "AppChanges",
                            "Successfully removed uninstalled app from DB: $packageName"
                        )
                    } catch (e: Exception) {
                        Log.e("AppChanges", "Failed to remove uninstalled app: $packageName", e)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }
}
