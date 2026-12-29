package com.amnpardaz.firewall.features.firewall_management.data.parser

import com.amnpardaz.firewall.features.firewall_management.domain.model.PacketInfo
import java.net.InetAddress

object IPv6PacketParser {

    private const val IPV6_HEADER_SIZE = 40

    // IPv6 Next Header values
    private const val TCP = 6
    private const val UDP = 17
    private const val HOP_BY_HOP = 0
    private const val ROUTING = 43
    private const val FRAGMENT = 44
    private const val ESP = 50
    private const val AH = 51
    private const val ICMPV6 = 58
    private const val NO_NEXT_HEADER = 59
    private const val DESTINATION_OPTIONS = 60

    fun parse(
        packet: ByteArray,
        length: Int
    ): PacketInfo? {

        if (length < IPV6_HEADER_SIZE || length > packet.size) {
            return null
        }

        // IPv6 version
        val version = (packet[0].toInt() ushr 4) and 0x0F

        if (version != 6) return null

        // Payload length: bytes 4 and 5
        val payloadLength =
            ((packet[4].toInt() and 0xFF) shl 8) or
                    (packet[5].toInt() and 0xFF)

        val totalLength = IPV6_HEADER_SIZE + payloadLength

        if (totalLength > length) return null

        // Initial Next Header
        var nextHeader = packet[6].toInt() and 0xFF

        // IPv6 addresses
        val sourceIp = readIpv6Address(packet, 8)
        val destinationIp = readIpv6Address(packet, 24)

        var offset = IPV6_HEADER_SIZE
        var headerLength = IPV6_HEADER_SIZE

        var isNonInitialFragment = false

        // Process extension headers
        while (true) {

            when (nextHeader) {

                HOP_BY_HOP,
                ROUTING,
                DESTINATION_OPTIONS -> {

                    if (offset + 2 > totalLength) return null

                    val followingHeader =
                        packet[offset].toInt() and 0xFF

                    val extensionLength =
                        ((packet[offset + 1].toInt() and 0xFF) + 1) * 8

                    if (offset + extensionLength > totalLength) {
                        return null
                    }

                    nextHeader = followingHeader
                    offset += extensionLength
                    headerLength += extensionLength
                }

                FRAGMENT -> {

                    if (offset + 8 > totalLength) return null

                    val followingHeader =
                        packet[offset].toInt() and 0xFF

                    val fragmentOffsetAndFlags =
                        ((packet[offset + 2].toInt() and 0xFF) shl 8) or
                                (packet[offset + 3].toInt() and 0xFF)

                    val fragmentOffset =
                        (fragmentOffsetAndFlags shr 3) and 0x1FFF

                    isNonInitialFragment = fragmentOffset != 0

                    nextHeader = followingHeader
                    offset += 8
                    headerLength += 8

                    // Non-initial fragments don't contain transport headers.
                    if (isNonInitialFragment) break
                }

                AH -> {

                    if (offset + 2 > totalLength) return null

                    val followingHeader =
                        packet[offset].toInt() and 0xFF

                    val extensionLength =
                        ((packet[offset + 1].toInt() and 0xFF) + 2) * 4

                    if (offset + extensionLength > totalLength) {
                        return null
                    }

                    nextHeader = followingHeader
                    offset += extensionLength
                    headerLength += extensionLength
                }

                else -> break
            }
        }

        var sourcePort = -1
        var destinationPort = -1

        if (!isNonInitialFragment &&
            (nextHeader == TCP || nextHeader == UDP)
        ) {

            if (offset + 4 > totalLength) return null

            sourcePort = readPort(packet, offset)
            destinationPort = readPort(packet, offset + 2)
        }

        return PacketInfo(
            version = version,
            sourceIp = sourceIp,
            destinationIp = destinationIp,
            protocol = nextHeader,
            totalLength = totalLength,
            headerLength = headerLength,
            sourcePort = sourcePort,
            destinationPort = destinationPort
        )
    }

    private fun readPort(
        packet: ByteArray,
        offset: Int
    ): Int {
        return ((packet[offset].toInt() and 0xFF) shl 8) or
                (packet[offset + 1].toInt() and 0xFF)
    }

    private fun readIpv6Address(
        packet: ByteArray,
        offset: Int
    ): String {

        val addressBytes = packet.copyOfRange(offset, offset + 16)

        return InetAddress.getByAddress(addressBytes).hostAddress
    }
}