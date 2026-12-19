package com.amnpardaz.firewall.features.firewall_management.data.utils



fun Long.formatKB(): String {
    return "%.2f KB".format(this / 1024.0)
}