package com.amnpardaz.firewall.features.managing_device_apps.data.mapper

import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import com.amnpardaz.firewall.features.managing_device_apps.data.database.entity.AppInformationEntity
import com.amnpardaz.firewall.features.managing_device_apps.data.model.AppInformationUiModel
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel


fun AppInformationModel.toUiModel(
    packageManager: PackageManager,
): AppInformationUiModel {

    val icon = try {
        packageManager.getApplicationIcon(packageName)
    } catch (_: PackageManager.NameNotFoundException) {
        throw PackageManager.NameNotFoundException()
    }

    return AppInformationUiModel(
        icon = icon,
        appName = appName,
        packageName = packageName,
        totalInternetUsage = totalInternetUsage,
        internetUsageAfterFirewall = internetUsageAfterFirewall,
        mobileDataAllowed = mobileDataAllowed,
        wifiAllowed = wifiAllowed,
        roamingBlocked = roamingBlocked,
        uid = uid
    )
}

fun AppInformationUiModel.toAppInformationModel(): AppInformationModel {
    return AppInformationModel(
        uid = uid,
        appName = appName,
        packageName = packageName,
        totalInternetUsage = totalInternetUsage,
        internetUsageAfterFirewall = internetUsageAfterFirewall,
        mobileDataAllowed = mobileDataAllowed,
        wifiAllowed = wifiAllowed,
        roamingBlocked = roamingBlocked
    )
}

fun AppInformationEntity.toDomain(): AppInformationModel {
    return AppInformationModel(
        appName = appName,
        packageName = packageName,
        totalInternetUsage = totalInternetUsage,
        mobileDataAllowed = mobileDataAllowed,
        wifiAllowed = wifiAllowed,
        roamingBlocked = roamingBlocked,
        internetUsageAfterFirewall = internetUsageAfterFirewall,
        uid = uid
    )
}

fun AppInformationModel.toEntity(): AppInformationEntity {
    return AppInformationEntity(
        appName = appName,
        packageName = packageName,
        totalInternetUsage = totalInternetUsage,
        mobileDataAllowed = mobileDataAllowed,
        wifiAllowed = wifiAllowed,
        roamingBlocked = roamingBlocked,
        uid = uid,
        internetUsageAfterFirewall = internetUsageAfterFirewall
    )
}