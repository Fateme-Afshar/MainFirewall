package com.amnpardaz.firewall.core.data.shreMethods

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Process
import kotlin.use


fun hasUsageStatsPermission(context: Context): Boolean {
    return try {
        val appOps = context.getSystemService(
            Context.APP_OPS_SERVICE
        ) as AppOpsManager

        val mode = appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
        mode == AppOpsManager.MODE_ALLOWED
    } catch (e: Exception) {
        false
    }
}

fun getAppNetworkUsage(
    context: Context,
    packageName: String
): Long {
    return try {
        val pm = context.packageManager
        val packageInfo = pm.getPackageInfo(packageName, 0)
        val appInfo = pm.getApplicationInfo(packageName, 0)
        getAppNetworkUsage(context, appInfo.uid, packageInfo.firstInstallTime)
    } catch (e: Exception) {
        0L
    }
}


@SuppressLint("ServiceCast")
fun getAppNetworkUsage(
    context: Context,
    uid: Int,
    startTime: Long
): Long {
    return try {
        if (!hasUsageStatsPermission(context)) return 0L

        val endTime = System.currentTimeMillis()
        val manager =
            context.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager

        var download = 0L
        var upload = 0L

        val mobileDataState = manager.queryDetailsForUid(
            ConnectivityManager.TYPE_MOBILE,
            null,
            startTime,
            endTime,
            uid
        )

        val wifiState = manager.queryDetailsForUid(
            ConnectivityManager.TYPE_WIFI,
            null,
            startTime,
            endTime,
            uid
        )

        val bucket = NetworkStats.Bucket()

        mobileDataState.use { stats ->
            while (stats.hasNextBucket()) {
                stats.getNextBucket(bucket)
                download += bucket.rxBytes
                upload += bucket.txBytes
            }
        }

        wifiState.use { stats ->
            while (stats.hasNextBucket()) {
                stats.getNextBucket(bucket)
                download += bucket.rxBytes
                upload += bucket.txBytes
            }
        }

        download + upload
    } catch (e: Exception) {
        0L
    }
}