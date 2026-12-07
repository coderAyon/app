package com.example.app.service.vpn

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

    private const val PROTOCOL_UDP = 17
    private const val DNS_PORT = 53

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
}
