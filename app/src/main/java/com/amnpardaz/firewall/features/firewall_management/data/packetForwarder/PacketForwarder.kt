package com.amnpardaz.firewall.features.firewall_management.data.packetForwarder

import android.net.VpnService
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.DatagramChannel
import java.util.concurrent.ConcurrentHashMap

class PacketForwarder(
    private val vpnService: VpnService,
    private val tunFd: FileDescriptor,
    private val vpnAddress: InetAddress // e.g. InetAddress.getByName("10.0.0.2")
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tunOut = FileOutputStream(tunFd)
    private val tunWriteLock = Any()

    private data class FlowKey(
        val srcIp: Int,
        val srcPort: Int,
        val dstIp: Int,
        val dstPort: Int
    )

    private data class UdpSession(
        val channel: DatagramChannel,
        val readerJob: Job
    )

    private val udpSessions = ConcurrentHashMap<FlowKey, UdpSession>()

    fun forwardIpv4Packet(packet: ByteArray, length: Int) {
        if (length < 20) return

        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (length < ihl) return

        val protocol = packet[9].toInt() and 0xFF
        val srcIpInt = readInt(packet, 12)
        val dstIpInt = readInt(packet, 16)

        when (protocol) {
            17 -> handleUdpIpv4(packet, length, ihl, srcIpInt, dstIpInt) // UDP
            6 -> handleTcpIpv4(packet, length, ihl)                      // TCP -> userspace stack
            else -> Log.v("PacketForwarder", "Skipping protocol=$protocol")
        }
    }

    private fun handleUdpIpv4(
        packet: ByteArray,
        length: Int,
        ihl: Int,
        srcIpInt: Int,
        dstIpInt: Int
    ) {
        if (length < ihl + 8) return

        val srcPort = readUnsignedShort(packet, ihl)
        val dstPort = readUnsignedShort(packet, ihl + 2)
        val payloadOffset = ihl + 8
        val payloadLen = length - payloadOffset
        if (payloadLen < 0) return

        val key = FlowKey(srcIpInt, srcPort, dstIpInt, dstPort)
        val session = udpSessions.computeIfAbsent(key) {
            openUdpSession(key, srcIpInt, srcPort, dstIpInt, dstPort)
        }

        val payload = ByteBuffer.wrap(packet, payloadOffset, payloadLen)
        try {
            while (payload.hasRemaining()) {
                session.channel.write(payload)
            }
        } catch (e: Exception) {
            Log.w("PacketForwarder", "UDP write failed for $dstIpInt:$dstPort", e)
            closeSession(key)
        }
    }

    private fun openUdpSession(
        key: FlowKey,
        srcIpInt: Int,
        srcPort: Int,
        dstIpInt: Int,
        dstPort: Int
    ): UdpSession {
        val channel = DatagramChannel.open()
        channel.configureBlocking(true)
        channel.socket().soTimeout = 30000

        // Critical: bypass the VPN for the upstream socket
        if (!vpnService.protect(channel.socket())) {
            channel.close()
            throw IllegalStateException("VpnService.protect() failed for UDP channel")
        }

        val dstAddr = InetAddress.getByAddress(intToBytes(dstIpInt))
        channel.connect(InetSocketAddress(dstAddr, dstPort))

        val readerJob = scope.launch {
            val recvBuf = ByteBuffer.allocate(32767)
            try {
                while (isActive && channel.isOpen) {
                    recvBuf.clear()
                    val read = channel.read(recvBuf)
                    if (read <= 0) continue

                    val replyPacket = buildIpv4UdpPacket(
                        srcIp = intToBytes(dstIpInt),
                        srcPort = dstPort,
                        dstIp = vpnAddress.address, // or intToBytes(srcIpInt)
                        dstPort = srcPort,
                        payload = recvBuf.array(),
                        payloadLength = read
                    )
                    writeToTun(replyPacket)
                }
            } catch (_: Exception) {
                // Socket closed or timed out
            } finally {
                udpSessions.remove(key)
                runCatching { channel.close() }
            }
        }

        return UdpSession(channel, readerJob)
    }

    private fun handleTcpIpv4(packet: ByteArray, length: Int, ihl: Int) {
        // Hook your userspace TCP stack here (e.g., JNI tun2socks / lwIP / smoltcp),
        // ensuring any upstream sockets it creates are protected via vpnService.protect().
        Log.d("PacketForwarder", "TCP packet (${length - ihl} payload bytes) requires userspace stack")
    }

    private fun writeToTun(rawPacket: ByteArray) {
        synchronized(tunWriteLock) {
            tunOut.write(rawPacket)
        }
    }

    private fun closeSession(key: FlowKey) {
        udpSessions.remove(key)?.let { session ->
            session.readerJob.cancel()
            runCatching { session.channel.close() }
        }
    }

    fun close() {
        udpSessions.keys.toList().forEach { closeSession(it) }
        scope.cancel()
        runCatching { tunOut.close() }
    }

    // Minimal IPv4 + UDP header builder (compute proper IP & UDP checksums in production)
    private fun buildIpv4UdpPacket(
        srcIp: ByteArray,
        srcPort: Int,
        dstIp: ByteArray,
        dstPort: Int,
        payload: ByteArray,
        payloadLength: Int
    ): ByteArray {
        val udpLen = 8 + payloadLength
        val totalLen = 20 + udpLen
        val out = ByteArray(totalLen)

        // IPv4 header
        out[0] = 0x45.toByte()
        out[2] = ((totalLen ushr 8) and 0xFF).toByte()
        out[3] = (totalLen and 0xFF).toByte()
        out[6] = 0x40.toByte() // Don't Fragment
        out[8] = 64.toByte()   // TTL
        out[9] = 17.toByte()   // UDP
        System.arraycopy(srcIp, 0, out, 12, 4)
        System.arraycopy(dstIp, 0, out, 16, 4)

        val ipChecksum = computeChecksum(out, 0, 20)
        out[10] = ((ipChecksum ushr 8) and 0xFF).toByte()
        out[11] = (ipChecksum and 0xFF).toByte()

        // UDP header
        out[20] = ((srcPort ushr 8) and 0xFF).toByte()
        out[21] = (srcPort and 0xFF).toByte()
        out[22] = ((dstPort ushr 8) and 0xFF).toByte()
        out[23] = (dstPort and 0xFF).toByte()
        out[24] = ((udpLen ushr 8) and 0xFF).toByte()
        out[25] = (udpLen and 0xFF).toByte()

        System.arraycopy(payload, 0, out, 28, payloadLength)
        return out
    }

    private fun computeChecksum(buf: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            sum += ((buf[i].toInt() and 0xFF) shl 8) or (buf[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < end) {
            sum += (buf[i].toInt() and 0xFF) shl 8
        }
        while (sum ushr 16 != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return sum.inv().toInt() and 0xFFFF
    }

    private fun readUnsignedShort(buf: ByteArray, offset: Int): Int =
        ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)

    private fun readInt(buf: ByteArray, offset: Int): Int =
        ((buf[offset].toInt() and 0xFF) shl 24) or
                ((buf[offset + 1].toInt() and 0xFF) shl 16) or
                ((buf[offset + 2].toInt() and 0xFF) shl 8) or
                (buf[offset + 3].toInt() and 0xFF)

    private fun intToBytes(value: Int): ByteArray = byteArrayOf(
        ((value ushr 24) and 0xFF).toByte(),
        ((value ushr 16) and 0xFF).toByte(),
        ((value ushr 8) and 0xFF).toByte(),
        (value and 0xFF).toByte()
    )


    private data class FlowKeyV6(
        val srcIp: ByteArray,
        val srcPort: Int,
        val dstIp: ByteArray,
        val dstPort: Int
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is FlowKeyV6) return false
            return srcPort == other.srcPort &&
                    dstPort == other.dstPort &&
                    srcIp.contentEquals(other.srcIp) &&
                    dstIp.contentEquals(other.dstIp)
        }

        override fun hashCode(): Int {
            var result = srcIp.contentHashCode()
            result = 31 * result + srcPort
            result = 31 * result + dstIp.contentHashCode()
            result = 31 * result + dstPort
            return result
        }
    }

    private val udpSessionsV6 = ConcurrentHashMap<FlowKeyV6, UdpSession>()
    private val vpnAddressV6 = InetAddress.getByName("fd00::2").address // 16 bytes

    fun forwardIpv6Packet(packet: ByteArray, length: Int) {
        // Fixed IPv6 header is 40 bytes (extension headers can sit between it and L4)
        if (length < 40) return

        val nextHeader = packet[6].toInt() and 0xFF
        val srcIp = packet.copyOfRange(8, 24)
        val dstIp = packet.copyOfRange(24, 40)

        when (nextHeader) {
            17 -> handleUdpIpv6(packet, length, headerOffset = 40, srcIp = srcIp, dstIp = dstIp)
            6 -> handleTcpIpv6(packet, length, headerOffset = 40) // Delegate to userspace stack
            else -> Log.v("PacketForwarder", "Skipping IPv6 nextHeader=$nextHeader")
        }
    }

    private fun handleUdpIpv6(
        packet: ByteArray,
        length: Int,
        headerOffset: Int,
        srcIp: ByteArray,
        dstIp: ByteArray
    ) {
        if (length < headerOffset + 8) return

        val srcPort = readUnsignedShort(packet, headerOffset)
        val dstPort = readUnsignedShort(packet, headerOffset + 2)
        val payloadOffset = headerOffset + 8
        val payloadLen = length - payloadOffset
        if (payloadLen < 0) return

        val key = FlowKeyV6(srcIp, srcPort, dstIp, dstPort)
        val session = udpSessionsV6.computeIfAbsent(key) {
            openUdpSessionV6(key, dstIp, dstPort, srcPort)
        }

        val payload = ByteBuffer.wrap(packet, payloadOffset, payloadLen)
        try {
            while (payload.hasRemaining()) {
                session.channel.write(payload)
            }
        } catch (e: Exception) {
            Log.w("PacketForwarder", "IPv6 UDP write failed", e)
            closeSessionV6(key)
        }
    }

    private fun openUdpSessionV6(
        key: FlowKeyV6,
        dstIp: ByteArray,
        dstPort: Int,
        srcPort: Int
    ): UdpSession {
        val channel = DatagramChannel.open()
        channel.configureBlocking(true)
        channel.socket().soTimeout = 30000

        if (!vpnService.protect(channel.socket())) {
            channel.close()
            throw IllegalStateException("VpnService.protect() failed for IPv6 UDP channel")
        }

        val dstAddr = InetAddress.getByAddress(dstIp)
        channel.connect(InetSocketAddress(dstAddr, dstPort))

        val readerJob = scope.launch {
            val recvBuf = ByteBuffer.allocate(32767)
            try {
                while (isActive && channel.isOpen) {
                    recvBuf.clear()
                    val read = channel.read(recvBuf)
                    if (read <= 0) continue

                    val reply = buildIpv6UdpPacket(
                        srcIp = dstIp,
                        srcPort = dstPort,
                        dstIp = vpnAddressV6,
                        dstPort = srcPort,
                        payload = recvBuf.array(),
                        payloadLength = read
                    )
                    writeToTun(reply)
                }
            } catch (_: Exception) {
                // Closed or timed out
            } finally {
                udpSessionsV6.remove(key)
                runCatching { channel.close() }
            }
        }

        return UdpSession(channel, readerJob)
    }

    private fun handleTcpIpv6(packet: ByteArray, length: Int, headerOffset: Int) {
        Log.d("PacketForwarder", "IPv6 TCP (${length - headerOffset} bytes) requires userspace stack")
    }

    private fun closeSessionV6(key: FlowKeyV6) {
        udpSessionsV6.remove(key)?.let { session ->
            session.readerJob.cancel()
            runCatching { session.channel.close() }
        }
    }

    private fun buildIpv6UdpPacket(
        srcIp: ByteArray,
        srcPort: Int,
        dstIp: ByteArray,
        dstPort: Int,
        payload: ByteArray,
        payloadLength: Int
    ): ByteArray {
        val udpLen = 8 + payloadLength
        val out = ByteArray(40 + udpLen)

        // IPv6 header (40 bytes)
        out[0] = 0x60.toByte() // Version 6
        out[4] = ((udpLen ushr 8) and 0xFF).toByte() // Payload length
        out[5] = (udpLen and 0xFF).toByte()
        out[6] = 17.toByte() // Next Header: UDP
        out[7] = 64.toByte() // Hop Limit
        System.arraycopy(srcIp, 0, out, 8, 16)
        System.arraycopy(dstIp, 0, out, 24, 16)

        // UDP header (8 bytes)
        val udpOffset = 40
        out[udpOffset] = ((srcPort ushr 8) and 0xFF).toByte()
        out[udpOffset + 1] = (srcPort and 0xFF).toByte()
        out[udpOffset + 2] = ((dstPort ushr 8) and 0xFF).toByte()
        out[udpOffset + 3] = (dstPort and 0xFF).toByte()
        out[udpOffset + 4] = ((udpLen ushr 8) and 0xFF).toByte()
        out[udpOffset + 5] = (udpLen and 0xFF).toByte()

        System.arraycopy(payload, 0, out, udpOffset + 8, payloadLength)

        // Mandatory IPv6 UDP checksum (pseudo-header + UDP header + payload)
        val checksum = computeIpv6UdpChecksum(srcIp, dstIp, out, udpOffset, udpLen)
        out[udpOffset + 6] = ((checksum ushr 8) and 0xFF).toByte()
        out[udpOffset + 7] = (checksum and 0xFF).toByte()

        return out
    }

    private fun computeIpv6UdpChecksum(
        srcIp: ByteArray,
        dstIp: ByteArray,
        packet: ByteArray,
        udpOffset: Int,
        udpLen: Int
    ): Int {
        var sum = 0L

        // Pseudo-header: src (16) + dst (16) + UDP length (4) + zeros (3) + next header (1)
        for (i in 0 until 16 step 2) {
            sum += ((srcIp[i].toInt() and 0xFF) shl 8) or (srcIp[i + 1].toInt() and 0xFF)
            sum += ((dstIp[i].toInt() and 0xFF) shl 8) or (dstIp[i + 1].toInt() and 0xFF)
        }
        sum += (udpLen ushr 16) and 0xFFFF
        sum += udpLen and 0xFFFF
        sum += 17L

        // UDP header + payload (checksum field is 0 in `packet`)
        var i = udpOffset
        val end = udpOffset + udpLen
        while (i + 1 < end) {
            sum += ((packet[i].toInt() and 0xFF) shl 8) or (packet[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < end) {
            sum += (packet[i].toInt() and 0xFF) shl 8
        }

        while (sum ushr 16 != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        val result = sum.inv().toInt() and 0xFFFF
        return if (result == 0) 0xFFFF else result
    }

}
