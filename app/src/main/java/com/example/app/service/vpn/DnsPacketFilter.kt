package com.example.app.service.vpn

import java.net.InetAddress
import java.nio.ByteBuffer

data class ParsedDnsPacket(
    val srcIp: ByteArray,
    val dstIp: ByteArray,
    val srcPort: Int,
    val dstPort: Int,
    val dnsPayload: ByteArray,
    val queriedDomain: String,
    val ipVersion: Int = 4
)

object DnsPacketFilter {

    private const val PROTOCOL_TCP = 6
    private const val PROTOCOL_UDP = 17
    private const val DNS_PORT = 53
    private const val HTTPS_PORT = 443
    private const val DOT_PORT = 853

    const val DNS_TYPE_A = 1
    const val DNS_TYPE_AAAA = 28
    const val DNS_TYPE_SVCB = 64
    const val DNS_TYPE_HTTPS = 65

    /** Whether a packet asks a DNS server, plain or encrypted, instead of an ordinary host. */
    fun isForResolver(packet: ByteArray, length: Int, resolvers: Set<InetAddress>): Boolean {
        if (length < 20) return false
        val isIpv4 = (packet[0].toInt() ushr 4) and 0x0F == 4
        val portAt = if (isIpv4) (packet[0].toInt() and 0x0F) * 4 + 2 else 42
        val protocol = packet[if (isIpv4) 9 else 6].toInt() and 0xFF
        if (length < portAt + 2 || (protocol != PROTOCOL_TCP && protocol != PROTOCOL_UDP)) return false
        val port = ((packet[portAt].toInt() and 0xFF) shl 8) or (packet[portAt + 1].toInt() and 0xFF)
        if (port == DNS_PORT || port == DOT_PORT) return true
        val address = if (isIpv4) packet.copyOfRange(16, 20) else packet.copyOfRange(24, 40)
        return port == HTTPS_PORT && InetAddress.getByAddress(address) in resolvers
    }

    fun parseUdpDnsQuery(packet: ByteArray, length: Int): ParsedDnsPacket? {
        if (length < 1) return null
        return when ((packet[0].toInt() ushr 4) and 0x0F) {
            4 -> parseIpv4UdpDnsQuery(packet, length)
            6 -> parseIpv6UdpDnsQuery(packet, length)
            else -> null
        }
    }

    fun parseIpv6UdpDnsQuery(packet: ByteArray, length: Int): ParsedDnsPacket? {
        if (length < 48) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 6) return null

        val payloadLen = ((packet[4].toInt() and 0xFF) shl 8) or (packet[5].toInt() and 0xFF)
        var nextHeader = packet[6].toInt() and 0xFF
        var offset = 40
        val expectedPacketLen = (40 + payloadLen).coerceAtMost(length)

        var extCount = 0
        while (nextHeader != PROTOCOL_UDP && extCount < 4) {
            extCount++
            when (nextHeader) {
                0, 43, 60 -> {
                    if (offset + 2 > expectedPacketLen) return null
                    nextHeader = packet[offset].toInt() and 0xFF
                    val extLen = ((packet[offset + 1].toInt() and 0xFF) + 1) * 8
                    if (extLen <= 0 || offset + extLen > expectedPacketLen) return null
                    offset += extLen
                }
                else -> return null
            }
        }
        if (nextHeader != PROTOCOL_UDP) return null
        if (expectedPacketLen < offset + 20) return null

        val srcIp = packet.copyOfRange(8, 24)
        val dstIp = packet.copyOfRange(24, 40)

        val udpStart = offset
        val srcPort = ((packet[udpStart].toInt() and 0xFF) shl 8) or (packet[udpStart + 1].toInt() and 0xFF)
        val dstPort = ((packet[udpStart + 2].toInt() and 0xFF) shl 8) or (packet[udpStart + 3].toInt() and 0xFF)
        if (dstPort != DNS_PORT) return null

        val udpLen = ((packet[udpStart + 4].toInt() and 0xFF) shl 8) or (packet[udpStart + 5].toInt() and 0xFF)
        val dnsStart = udpStart + 8
        val expectedEnd = (udpStart + udpLen).coerceAtMost(expectedPacketLen)
        if (expectedEnd - dnsStart < 12) return null

        val dnsPayload = packet.copyOfRange(dnsStart, expectedEnd)
        val flagsHigh = dnsPayload[2].toInt() and 0xFF
        if ((flagsHigh and 0x80) != 0) return null

        val domain = extractQuestionDomain(dnsPayload) ?: return null
        return ParsedDnsPacket(
            srcIp = srcIp,
            dstIp = dstIp,
            srcPort = srcPort,
            dstPort = dstPort,
            dnsPayload = dnsPayload,
            queriedDomain = domain,
            ipVersion = 6
        )
    }

    fun parseIpv4UdpDnsQuery(packet: ByteArray, length: Int): ParsedDnsPacket? {
        if (length < 28) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null

        val ipHeaderLen = (packet[0].toInt() and 0x0F) * 4
        if (ipHeaderLen < 20 || length < ipHeaderLen + 8) return null

        val protocol = packet[9].toInt() and 0xFF
        if (protocol != PROTOCOL_UDP) return null

        val srcIp = packet.copyOfRange(12, 16)
        val dstIp = packet.copyOfRange(16, 20)

        val udpStart = ipHeaderLen
        val srcPort = ((packet[udpStart].toInt() and 0xFF) shl 8) or (packet[udpStart + 1].toInt() and 0xFF)
        val dstPort = ((packet[udpStart + 2].toInt() and 0xFF) shl 8) or (packet[udpStart + 3].toInt() and 0xFF)
        if (dstPort != DNS_PORT) return null

        val udpLen = ((packet[udpStart + 4].toInt() and 0xFF) shl 8) or (packet[udpStart + 5].toInt() and 0xFF)
        val dnsStart = udpStart + 8
        val expectedEnd = (udpStart + udpLen).coerceAtMost(length)
        if (expectedEnd - dnsStart < 12) return null

        val dnsPayload = packet.copyOfRange(dnsStart, expectedEnd)
        // Verify QR == 0 (query)
        val flagsHigh = dnsPayload[2].toInt() and 0xFF
        if ((flagsHigh and 0x80) != 0) return null

        val domain = extractQuestionDomain(dnsPayload) ?: return null
        return ParsedDnsPacket(
            srcIp = srcIp,
            dstIp = dstIp,
            srcPort = srcPort,
            dstPort = dstPort,
            dnsPayload = dnsPayload,
            queriedDomain = domain
        )
    }

    fun extractQuestionDomain(dnsPayload: ByteArray): String? {
        if (dnsPayload.size < 13) return null
        val qdCount = ((dnsPayload[4].toInt() and 0xFF) shl 8) or (dnsPayload[5].toInt() and 0xFF)
        if (qdCount < 1) return null

        val labels = ArrayList<String>(4)
        var idx = 12
        var steps = 0
        while (idx < dnsPayload.size && steps < 64) {
            steps++
            val len = dnsPayload[idx].toInt() and 0xFF
            if (len == 0) {
                break
            }
            if ((len and 0xC0) != 0) {
                // Compression pointer not expected in first query name; abort cleanly
                return null
            }
            idx++
            if (idx + len > dnsPayload.size) return null
            val label = String(dnsPayload, idx, len, Charsets.US_ASCII)
            labels.add(label)
            idx += len
        }

        if (labels.isEmpty()) return null
        return labels.joinToString(".").lowercase()
    }

    fun matchesBlockedDomain(
        queriedDomain: String,
        blockedDomains: Set<String>,
        blockAdultHeuristics: Boolean = false
    ): Boolean {
        val clean = queriedDomain.trim().lowercase().trimEnd('.')
        if (clean.isBlank()) return false
        if (blockAdultHeuristics && com.example.app.domain.model.BlockedDomainsCatalog.isAdultDomainHost(clean)) {
            return true
        }
        if (blockedDomains.isEmpty()) return false
        for (blocked in blockedDomains) {
            val b = blocked.trim().lowercase().trimEnd('.')
            if (b.isBlank()) continue
            if (clean == b || clean.endsWith(".$b")) {
                return true
            }
        }
        return false
    }

    fun buildBlockedDnsResponse(request: ParsedDnsPacket): ByteArray {
        val reqDns = request.dnsPayload
        val qEnd = findQuestionSectionEnd(reqDns)
        val dnsResp = ByteArray(qEnd.coerceAtLeast(12))
        System.arraycopy(reqDns, 0, dnsResp, 0, dnsResp.size)

        // DNS Header flags: QR=1, AA=1, RD=1, RA=1, RCODE=3 (NXDOMAIN)
        dnsResp[2] = (0x81 or (reqDns[2].toInt() and 0x01)).toByte()
        dnsResp[3] = 0x83.toByte()
        // Keep QDCOUNT, zero out ANCOUNT, NSCOUNT, ARCOUNT
        for (i in 6 until 12) {
            dnsResp[i] = 0
        }

        return wrapDnsResponseInIpUdp(request, dnsResp)
    }

    fun extractQuestionType(dnsPayload: ByteArray): Int {
        if (dnsPayload.size < 17) return 0
        val qEnd = findQuestionSectionEnd(dnsPayload)
        if (qEnd < 16 || qEnd > dnsPayload.size) return 0
        val typeOffset = qEnd - 4
        return ((dnsPayload[typeOffset].toInt() and 0xFF) shl 8) or (dnsPayload[typeOffset + 1].toInt() and 0xFF)
    }

    fun buildEmptyNoErrorDnsPayload(reqDns: ByteArray): ByteArray {
        val qEnd = findQuestionSectionEnd(reqDns)
        val dnsResp = ByteArray(qEnd.coerceAtLeast(12))
        System.arraycopy(reqDns, 0, dnsResp, 0, dnsResp.size)
        // QR=1, AA=0, RD copied, RA=1, RCODE=0 (NOERROR)
        dnsResp[2] = (0x80 or (reqDns.getOrElse(2) { 0 }.toInt() and 0x01)).toByte()
        dnsResp[3] = 0x80.toByte()
        for (i in 6 until 12) {
            dnsResp[i] = 0
        }
        return dnsResp
    }

    fun buildAddressDnsPayload(
        reqDns: ByteArray,
        qType: Int,
        addresses: List<ByteArray>,
        ttlSeconds: Int = 120
    ): ByteArray? {
        val expectedAddrLen = when (qType) {
            DNS_TYPE_A -> 4
            DNS_TYPE_AAAA -> 16
            else -> return null
        }
        val validAddresses = addresses.filter { it.size == expectedAddrLen }
        if (validAddresses.isEmpty()) return null
        val qEnd = findQuestionSectionEnd(reqDns)
        if (qEnd < 16) return null

        val recordLen = 12 + expectedAddrLen
        val out = ByteArray(qEnd + validAddresses.size * recordLen)
        System.arraycopy(reqDns, 0, out, 0, qEnd)
        out[2] = (0x80 or (reqDns[2].toInt() and 0x01)).toByte()
        out[3] = 0x80.toByte()
        out[4] = 0x00
        out[5] = 0x01
        out[6] = ((validAddresses.size ushr 8) and 0xFF).toByte()
        out[7] = (validAddresses.size and 0xFF).toByte()
        out[8] = 0x00
        out[9] = 0x00
        out[10] = 0x00
        out[11] = 0x00

        var cursor = qEnd
        val buf = ByteBuffer.wrap(out)
        buf.position(cursor)
        for (addr in validAddresses) {
            // Pointer to QNAME at offset 12 (0xC00C)
            buf.putShort(0xC00C.toShort())
            buf.putShort(qType.toShort())
            buf.putShort(1.toShort()) // CLASS IN
            buf.putInt(ttlSeconds)
            buf.putShort(expectedAddrLen.toShort())
            buf.put(addr)
            cursor += recordLen
        }
        return out
    }

    fun wrapDnsResponseInIpUdp(request: ParsedDnsPacket, dnsResponse: ByteArray): ByteArray {
        return if (request.ipVersion == 6) {
            wrapDnsResponseInIpv6Udp(request, dnsResponse)
        } else {
            wrapDnsResponseInIpv4Udp(request, dnsResponse)
        }
    }

    fun wrapDnsResponseInIpv6Udp(request: ParsedDnsPacket, dnsResponse: ByteArray): ByteArray {
        val ipHeaderLen = 40
        val udpLen = 8 + dnsResponse.size
        val totalLen = ipHeaderLen + udpLen
        val out = ByteArray(totalLen)
        val buf = ByteBuffer.wrap(out)

        // IPv6 header (40 bytes)
        buf.put(0x60.toByte())
        buf.put(0x00.toByte())
        buf.putShort(0.toShort())
        buf.putShort(udpLen.toShort())
        buf.put(PROTOCOL_UDP.toByte())
        buf.put(64.toByte()) // Hop limit
        buf.put(request.dstIp) // 16-byte source
        buf.put(request.srcIp) // 16-byte destination

        // UDP header
        buf.putShort(request.dstPort.toShort())
        buf.putShort(request.srcPort.toShort())
        buf.putShort(udpLen.toShort())
        buf.putShort(0.toShort())
        buf.put(dnsResponse)

        val udpChecksum = computeUdpChecksum(
            srcIp = request.dstIp,
            dstIp = request.srcIp,
            udpSegment = out,
            udpOffset = ipHeaderLen,
            udpLength = udpLen
        )
        out[ipHeaderLen + 6] = ((udpChecksum ushr 8) and 0xFF).toByte()
        out[ipHeaderLen + 7] = (udpChecksum and 0xFF).toByte()
        return out
    }

    fun wrapDnsResponseInIpv4Udp(request: ParsedDnsPacket, dnsResponse: ByteArray): ByteArray {
        val ipHeaderLen = 20
        val udpLen = 8 + dnsResponse.size
        val totalLen = ipHeaderLen + udpLen
        val out = ByteArray(totalLen)
        val buf = ByteBuffer.wrap(out)

        // IPv4 header
        buf.put(0x45.toByte()) // Version 4, IHL 5
        buf.put(0x00.toByte())
        buf.putShort(totalLen.toShort())
        buf.putShort(0x0000.toShort()) // Identification
        buf.putShort(0x4000.toShort()) // Don't fragment
        buf.put(64.toByte()) // TTL
        buf.put(PROTOCOL_UDP.toByte())
        buf.putShort(0.toShort()) // Checksum placeholder
        buf.put(request.dstIp) // Swapped: VPN DNS server is now source
        buf.put(request.srcIp) // Swapped: client app is now destination

        val ipChecksum = computeIpv4Checksum(out, ipHeaderLen)
        out[10] = ((ipChecksum ushr 8) and 0xFF).toByte()
        out[11] = (ipChecksum and 0xFF).toByte()

        // UDP header
        buf.putShort(request.dstPort.toShort())
        buf.putShort(request.srcPort.toShort())
        buf.putShort(udpLen.toShort())
        buf.putShort(0.toShort()) // UDP checksum placeholder
        buf.put(dnsResponse)

        val udpChecksum = computeUdpChecksum(
            srcIp = request.dstIp,
            dstIp = request.srcIp,
            udpSegment = out,
            udpOffset = ipHeaderLen,
            udpLength = udpLen
        )
        out[ipHeaderLen + 6] = ((udpChecksum ushr 8) and 0xFF).toByte()
        out[ipHeaderLen + 7] = (udpChecksum and 0xFF).toByte()

        return out
    }

    private fun findQuestionSectionEnd(dns: ByteArray): Int {
        if (dns.size <= 12) return dns.size
        var idx = 12
        var steps = 0
        while (idx < dns.size && steps < 64) {
            steps++
            val len = dns[idx].toInt() and 0xFF
            if (len == 0) {
                idx++
                break
            }
            if ((len and 0xC0) != 0) {
                idx += 2
                break
            }
            idx += 1 + len
        }
        // QTYPE (2 bytes) + QCLASS (2 bytes)
        return (idx + 4).coerceAtMost(dns.size)
    }

    private fun computeIpv4Checksum(header: ByteArray, length: Int): Int {
        var sum = 0L
        var i = 0
        while (i < length) {
            if (i == 10) {
                i += 2
                continue
            }
            val word = ((header[i].toInt() and 0xFF) shl 8) or (header[i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFF).toInt()
    }

    private fun computeUdpChecksum(
        srcIp: ByteArray,
        dstIp: ByteArray,
        udpSegment: ByteArray,
        udpOffset: Int,
        udpLength: Int
    ): Int {
        var sum = 0L
        var ipIdx = 0
        while (ipIdx + 1 < srcIp.size) {
            sum += ((srcIp[ipIdx].toInt() and 0xFF) shl 8) or (srcIp[ipIdx + 1].toInt() and 0xFF)
            ipIdx += 2
        }
        ipIdx = 0
        while (ipIdx + 1 < dstIp.size) {
            sum += ((dstIp[ipIdx].toInt() and 0xFF) shl 8) or (dstIp[ipIdx + 1].toInt() and 0xFF)
            ipIdx += 2
        }
        sum += PROTOCOL_UDP
        sum += udpLength

        var i = 0
        while (i + 1 < udpLength) {
            if (i == 6) {
                i += 2
                continue
            }
            val word = ((udpSegment[udpOffset + i].toInt() and 0xFF) shl 8) or
                (udpSegment[udpOffset + i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        if (udpLength % 2 != 0) {
            sum += (udpSegment[udpOffset + udpLength - 1].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        val result = (sum.inv() and 0xFFFF).toInt()
        return if (result == 0) 0xFFFF else result
    }

    /**
     * Builds an immediate TCP RST+ACK packet when Android probes DoT (:853) or falls back to
     * TCP DNS (:53) against the virtual DNS endpoint so netd falls back to UDP:53 without stalling.
     */
    fun buildTcpResetForBlockedProbe(
        packet: ByteArray,
        length: Int,
        targetPorts: Set<Int> = setOf(DNS_PORT, DOT_PORT)
    ): ByteArray? {
        if (length < 40) return null
        return when ((packet[0].toInt() ushr 4) and 0x0F) {
            4 -> buildIpv4TcpReset(packet, length, targetPorts)
            6 -> buildIpv6TcpReset(packet, length, targetPorts)
            else -> null
        }
    }

    private fun buildIpv4TcpReset(
        packet: ByteArray,
        length: Int,
        targetPorts: Set<Int>
    ): ByteArray? {
        val ipHeaderLen = (packet[0].toInt() and 0x0F) * 4
        if (ipHeaderLen < 20 || length < ipHeaderLen + 20) return null
        if ((packet[9].toInt() and 0xFF) != PROTOCOL_TCP) return null

        val tcpStart = ipHeaderLen
        val flags = packet[tcpStart + 13].toInt() and 0xFF
        val isSynOnly = (flags and 0x02) != 0 && (flags and 0x10) == 0 && (flags and 0x04) == 0
        if (!isSynOnly) return null

        val srcPort = ((packet[tcpStart].toInt() and 0xFF) shl 8) or (packet[tcpStart + 1].toInt() and 0xFF)
        val dstPort = ((packet[tcpStart + 2].toInt() and 0xFF) shl 8) or (packet[tcpStart + 3].toInt() and 0xFF)
        if (dstPort !in targetPorts) return null

        val seqNum = ((packet[tcpStart + 4].toLong() and 0xFF) shl 24) or
            ((packet[tcpStart + 5].toLong() and 0xFF) shl 16) or
            ((packet[tcpStart + 6].toLong() and 0xFF) shl 8) or
            (packet[tcpStart + 7].toLong() and 0xFF)
        val ackNum = (seqNum + 1L) and 0xFFFF_FFFFL

        val totalLen = 40
        val out = ByteArray(totalLen)
        out[0] = 0x45.toByte()
        out[1] = 0x00
        out[2] = ((totalLen ushr 8) and 0xFF).toByte()
        out[3] = (totalLen and 0xFF).toByte()
        out[4] = packet[5]
        out[5] = packet[4]
        out[6] = 0x40
        out[7] = 0x00
        out[8] = 64
        out[9] = PROTOCOL_TCP.toByte()
        System.arraycopy(packet, 16, out, 12, 4)
        System.arraycopy(packet, 12, out, 16, 4)

        val ipSum = computeIpv4Checksum(out, 20)
        out[10] = ((ipSum ushr 8) and 0xFF).toByte()
        out[11] = (ipSum and 0xFF).toByte()

        val outTcp = 20
        out[outTcp] = ((dstPort ushr 8) and 0xFF).toByte()
        out[outTcp + 1] = (dstPort and 0xFF).toByte()
        out[outTcp + 2] = ((srcPort ushr 8) and 0xFF).toByte()
        out[outTcp + 3] = (srcPort and 0xFF).toByte()
        out[outTcp + 8] = ((ackNum ushr 24) and 0xFF).toByte()
        out[outTcp + 9] = ((ackNum ushr 16) and 0xFF).toByte()
        out[outTcp + 10] = ((ackNum ushr 8) and 0xFF).toByte()
        out[outTcp + 11] = (ackNum and 0xFF).toByte()
        out[outTcp + 12] = 0x50.toByte()
        out[outTcp + 13] = 0x14.toByte()
        out[outTcp + 14] = 0x00
        out[outTcp + 15] = 0x00

        val srcIp = out.copyOfRange(12, 16)
        val dstIp = out.copyOfRange(16, 20)
        val tcpSum = computeTransportChecksum(
            protocol = PROTOCOL_TCP,
            srcIp = srcIp,
            dstIp = dstIp,
            segment = out,
            offset = outTcp,
            length = 20,
            checksumFieldOffset = 16
        )
        out[outTcp + 16] = ((tcpSum ushr 8) and 0xFF).toByte()
        out[outTcp + 17] = (tcpSum and 0xFF).toByte()
        return out
    }

    private fun buildIpv6TcpReset(
        packet: ByteArray,
        length: Int,
        targetPorts: Set<Int>
    ): ByteArray? {
        if (length < 60) return null
        if ((packet[6].toInt() and 0xFF) != PROTOCOL_TCP) return null

        val tcpStart = 40
        val flags = packet[tcpStart + 13].toInt() and 0xFF
        val isSynOnly = (flags and 0x02) != 0 && (flags and 0x10) == 0 && (flags and 0x04) == 0
        if (!isSynOnly) return null

        val srcPort = ((packet[tcpStart].toInt() and 0xFF) shl 8) or (packet[tcpStart + 1].toInt() and 0xFF)
        val dstPort = ((packet[tcpStart + 2].toInt() and 0xFF) shl 8) or (packet[tcpStart + 3].toInt() and 0xFF)
        if (dstPort !in targetPorts) return null

        val seqNum = ((packet[tcpStart + 4].toLong() and 0xFF) shl 24) or
            ((packet[tcpStart + 5].toLong() and 0xFF) shl 16) or
            ((packet[tcpStart + 6].toLong() and 0xFF) shl 8) or
            (packet[tcpStart + 7].toLong() and 0xFF)
        val ackNum = (seqNum + 1L) and 0xFFFF_FFFFL

        val out = ByteArray(60)
        val buf = ByteBuffer.wrap(out)
        buf.put(0x60.toByte())
        buf.put(0x00.toByte())
        buf.putShort(0.toShort())
        buf.putShort(20.toShort()) // TCP length
        buf.put(PROTOCOL_TCP.toByte())
        buf.put(64.toByte())
        // Swapped src & dst 16-byte addresses
        System.arraycopy(packet, 24, out, 8, 16)
        System.arraycopy(packet, 8, out, 24, 16)

        val outTcp = 40
        out[outTcp] = ((dstPort ushr 8) and 0xFF).toByte()
        out[outTcp + 1] = (dstPort and 0xFF).toByte()
        out[outTcp + 2] = ((srcPort ushr 8) and 0xFF).toByte()
        out[outTcp + 3] = (srcPort and 0xFF).toByte()
        out[outTcp + 8] = ((ackNum ushr 24) and 0xFF).toByte()
        out[outTcp + 9] = ((ackNum ushr 16) and 0xFF).toByte()
        out[outTcp + 10] = ((ackNum ushr 8) and 0xFF).toByte()
        out[outTcp + 11] = (ackNum and 0xFF).toByte()
        out[outTcp + 12] = 0x50.toByte()
        out[outTcp + 13] = 0x14.toByte()

        val srcIp = out.copyOfRange(8, 24)
        val dstIp = out.copyOfRange(24, 40)
        val tcpSum = computeTransportChecksum(
            protocol = PROTOCOL_TCP,
            srcIp = srcIp,
            dstIp = dstIp,
            segment = out,
            offset = outTcp,
            length = 20,
            checksumFieldOffset = 16
        )
        out[outTcp + 16] = ((tcpSum ushr 8) and 0xFF).toByte()
        out[outTcp + 17] = (tcpSum and 0xFF).toByte()
        return out
    }

    private fun computeTransportChecksum(
        protocol: Int,
        srcIp: ByteArray,
        dstIp: ByteArray,
        segment: ByteArray,
        offset: Int,
        length: Int,
        checksumFieldOffset: Int
    ): Int {
        var sum = 0L
        var ipIdx = 0
        while (ipIdx + 1 < srcIp.size) {
            sum += ((srcIp[ipIdx].toInt() and 0xFF) shl 8) or (srcIp[ipIdx + 1].toInt() and 0xFF)
            ipIdx += 2
        }
        ipIdx = 0
        while (ipIdx + 1 < dstIp.size) {
            sum += ((dstIp[ipIdx].toInt() and 0xFF) shl 8) or (dstIp[ipIdx + 1].toInt() and 0xFF)
            ipIdx += 2
        }
        sum += protocol
        sum += length

        var i = 0
        while (i + 1 < length) {
            if (i == checksumFieldOffset) {
                i += 2
                continue
            }
            val word = ((segment[offset + i].toInt() and 0xFF) shl 8) or
                (segment[offset + i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        if (length % 2 != 0) {
            sum += (segment[offset + length - 1].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        val result = (sum.inv() and 0xFFFF).toInt()
        return if (result == 0) 0xFFFF else result
    }
}
