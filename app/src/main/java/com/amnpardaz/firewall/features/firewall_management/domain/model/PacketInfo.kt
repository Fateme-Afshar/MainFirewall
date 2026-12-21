package com.amnpardaz.firewall.features.firewall_management.domain.model

data class PacketInfo(
    val sourceIp: String,
    val destinationIp: String,
    val protocol: Int,
    val totalLength: Int,
    val headerLength: Int,
    val sourcePort : Int,
    val destinationPort : Int
)