package com.amnpardaz.firewall.features.managing_device_apps.data.broadcastReceiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel
import com.amnpardaz.firewall.features.managing_device_apps.domain.usecase.DeleteApplicationUseCase
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class UnInstallingApplicationReceiver : BroadcastReceiver() {

    @Inject
    lateinit var deleteApplicationUseCase: DeleteApplicationUseCase

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_PACKAGE_REMOVED) return

        val packageName = intent.data?.schemeSpecificPart ?: return

        val isReplacing = intent.getBooleanExtra(
            Intent.EXTRA_REPLACING,
            false
        )

        if (isReplacing) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                deleteApplicationUseCase.deleteDeviceApplication(
                    packageName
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