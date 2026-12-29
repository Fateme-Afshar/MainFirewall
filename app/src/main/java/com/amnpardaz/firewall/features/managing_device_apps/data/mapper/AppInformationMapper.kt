package com.amnpardaz.firewall.features.managing_device_apps.data.mapper

import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import com.amnpardaz.firewall.features.managing_device_apps.data.database.entity.AppInformationEntity
import com.amnpardaz.firewall.features.managing_device_apps.data.model.AppInformationUiModel
import com.amnpardaz.firewall.features.managing_device_apps.data.model.AppListModel
import com.amnpardaz.firewall.features.managing_device_apps.domain.model.AppInformationModel


fun AppInformationModel.toUiModel(
    icon: Drawable,isSystemApp: Boolean
): AppInformationUiModel {
    return AppInformationUiModel(
        icon = icon,
        appName = appName,
        packageName = packageName,
        totalInternetUsage = totalInternetUsage,
        internetUsageAfterFirewall = internetUsageAfterFirewall,
        mobileDataAllowed = mobileDataAllowed,
        wifiAllowed = wifiAllowed,
        uid = uid,
        isSystemApp = isSystemApp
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
        wifiAllowed = wifiAllowed
    )
}

fun AppInformationEntity.toDomain(): AppInformationModel {
    return AppInformationModel(
        appName = appName,
        packageName = packageName,
        totalInternetUsage = totalInternetUsage,
        mobileDataAllowed = mobileDataAllowed,
        wifiAllowed = wifiAllowed,
        internetUsageAfterFirewall = internetUsageAfterFirewall,
        uid = uid
    )
}

fun AppListModel.toDomain(): AppInformationModel {
    return AppInformationModel(
        appName = appName,
        packageName = packageName,
        totalInternetUsage = 0,
        mobileDataAllowed = mobileDataAllowed,
        wifiAllowed = wifiAllowed,
        internetUsageAfterFirewall = 0,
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
        uid = uid,
        internetUsageAfterFirewall = internetUsageAfterFirewall
    )
}