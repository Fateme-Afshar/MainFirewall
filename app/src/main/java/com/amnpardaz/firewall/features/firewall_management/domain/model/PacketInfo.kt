package com.amnpardaz.firewallapplication.features.firewall_management.domain.model

data class PacketInfo(
    val sourceIp: String,
    val destinationIp: String,
    val protocol: Int,
    val totalLength: Int,
    val headerLength: Int
)