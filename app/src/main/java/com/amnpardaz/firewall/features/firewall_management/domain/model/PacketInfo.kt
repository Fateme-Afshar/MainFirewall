package com.amnpardaz.firewall.features.firewall_management.domain.model

data class PacketInfo(
    // NetGard Packet.version (ServiceSinkhole IPKey uses version)
    val version: Int,
    val sourceIp: String,
    val destinationIp: String,
    val protocol: Int,
    val totalLength: Int,
    val headerLength: Int,
    val sourcePort : Int,
    val destinationPort : Int
)