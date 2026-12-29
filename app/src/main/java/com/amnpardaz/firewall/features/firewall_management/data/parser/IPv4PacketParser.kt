package com.amnpardaz.firewall.features.firewall_management.data.parser

import com.amnpardaz.firewall.features.firewall_management.domain.model.PacketInfo

object IPv4PacketParser {
    fun parse(
        packet: ByteArray,
        length: Int
    ): PacketInfo? {

        if (length < 20 || length > packet.size) return null

        val version = (packet[0].toInt() ushr 4) and 0x0F
        val ihl = packet[0].toInt() and 0x0F

        if (version != 4 || ihl < 5) return null

        val headerLength = ihl * 4

        if (length < headerLength) return null

        val totalLength =
            ((packet[2].toInt() and 0xFF) shl 8) or
                    (packet[3].toInt() and 0xFF)

        if (totalLength < headerLength || totalLength > length) {
            return null
        }

        val protocol = packet[9].toInt() and 0xFF

        fun readIp(offset: Int): String {
            return (0..3).joinToString(".") { index ->
                (packet[offset + index].toInt() and 0xFF).toString()
            }
        }

        fun readPort(offset: Int): Int {
            return ((packet[offset].toInt() and 0xFF) shl 8) or
                    (packet[offset + 1].toInt() and 0xFF)
        }

        // TCP = 6, UDP = 17
        val sourcePort: Int
        val destinationPort: Int

        if (protocol == 6 || protocol == 17) {

            // Check minimum TCP/UDP header size
            if (totalLength < headerLength + 4) return null

            val transportOffset = headerLength

            sourcePort = readPort(transportOffset)
            destinationPort = readPort(transportOffset + 2)

        } else {
            sourcePort = -1
            destinationPort = -1
        }

        return PacketInfo(
            version = version,
            sourceIp = readIp(12),
            destinationIp = readIp(16),
            protocol = protocol,
            totalLength = totalLength,
            headerLength = headerLength,
            sourcePort = sourcePort,
            destinationPort = destinationPort
        )
    }

}