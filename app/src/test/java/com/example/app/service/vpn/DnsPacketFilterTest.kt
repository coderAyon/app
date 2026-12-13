package com.example.app.service.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class DnsPacketFilterTest {

    @Test
    fun `parses IPv4 UDP DNS query and matches blocked subdomains`() {
        val packet = buildIpv4UdpDnsQueryPacket(
            domain = "m.youtube.com",
            dstPort = 53,
            isResponse = false
        )

        val parsed = DnsPacketFilter.parseIpv4UdpDnsQuery(packet, packet.size)
        assertNotNull(parsed)
        assertEquals("m.youtube.com", parsed!!.queriedDomain)
        assertEquals(53, parsed.dstPort)

        val blocked = setOf("youtube.com", "pornhub.com")
        assertTrue(DnsPacketFilter.matchesBlockedDomain(parsed.queriedDomain, blocked))
        assertTrue(DnsPacketFilter.matchesBlockedDomain("WWW.PORNHUB.COM.", blocked))
        assertFalse(DnsPacketFilter.matchesBlockedDomain("myyoutube.com", blocked))
        assertFalse(DnsPacketFilter.matchesBlockedDomain("wikipedia.org", blocked))

        assertTrue(DnsPacketFilter.matchesBlockedDomain("newsite.xxx", emptySet(), blockAdultHeuristics = true))
        assertTrue(DnsPacketFilter.matchesBlockedDomain("video.porn", emptySet(), blockAdultHeuristics = true))
        assertFalse(DnsPacketFilter.matchesBlockedDomain("sussex.ac.uk", emptySet(), blockAdultHeuristics = true))
        assertFalse(DnsPacketFilter.matchesBlockedDomain("classic.com", emptySet(), blockAdultHeuristics = true))
    }

    @Test
    fun `ignores non-DNS UDP traffic and already-answered DNS packets`() {
        val nonDns = buildIpv4UdpDnsQueryPacket(domain = "example.com", dstPort = 443, isResponse = false)
        assertNull(DnsPacketFilter.parseIpv4UdpDnsQuery(nonDns, nonDns.size))

        val dnsResponse = buildIpv4UdpDnsQueryPacket(domain = "example.com", dstPort = 53, isResponse = true)
        assertNull(DnsPacketFilter.parseIpv4UdpDnsQuery(dnsResponse, dnsResponse.size))
    }

    @Test
    fun `builds valid NXDOMAIN IPv4 UDP response with swapped endpoints`() {
        val requestPacket = buildIpv4UdpDnsQueryPacket(
            domain = "tiktok.com",
            srcIp = byteArrayOf(10, 111, 222.toByte(), 1),
            dstIp = byteArrayOf(10, 111, 222.toByte(), 2),
            srcPort = 51234,
            dstPort = 53,
            txId = 0x4A2B
        )

        val parsed = DnsPacketFilter.parseIpv4UdpDnsQuery(requestPacket, requestPacket.size)!!
        val response = DnsPacketFilter.buildBlockedDnsResponse(parsed)

        assertTrue(response.size >= 28 + 12)
        // Version 4, IHL 5
        assertEquals(0x45, response[0].toInt() and 0xFF)
        // Protocol UDP (17)
        assertEquals(17, response[9].toInt() and 0xFF)
        // Swapped IPs: src is now 10.111.222.2, dst is 10.111.222.1
        assertEquals(2, response[15].toInt() and 0xFF)
        assertEquals(1, response[19].toInt() and 0xFF)
        // Swapped UDP ports: srcPort 53, dstPort 51234
        val respSrcPort = ((response[20].toInt() and 0xFF) shl 8) or (response[21].toInt() and 0xFF)
        val respDstPort = ((response[22].toInt() and 0xFF) shl 8) or (response[23].toInt() and 0xFF)
        assertEquals(53, respSrcPort)
        assertEquals(51234, respDstPort)
        // Preserved DNS Transaction ID
        assertEquals(0x4A, response[28].toInt() and 0xFF)
        assertEquals(0x2B, response[29].toInt() and 0xFF)
        // QR = 1 and RCODE = 3 (NXDOMAIN)
        assertTrue((response[30].toInt() and 0x80) != 0)
        assertEquals(3, response[31].toInt() and 0x0F)
    }

    private fun buildIpv4UdpDnsQueryPacket(
        domain: String,
        srcIp: ByteArray = byteArrayOf(10, 111, 222.toByte(), 1),
        dstIp: ByteArray = byteArrayOf(10, 111, 222.toByte(), 2),
        srcPort: Int = 50001,
        dstPort: Int = 53,
        txId: Int = 0x1234,
        isResponse: Boolean = false
    ): ByteArray {
        val questionBytes = encodeDnsQuestion(domain)
        val dnsPayload = ByteArray(12 + questionBytes.size).apply {
            this[0] = ((txId ushr 8) and 0xFF).toByte()
            this[1] = (txId and 0xFF).toByte()
            this[2] = if (isResponse) 0x81.toByte() else 0x01.toByte()
            this[3] = 0x00
            // QDCOUNT = 1
            this[4] = 0x00
            this[5] = 0x01
            System.arraycopy(questionBytes, 0, this, 12, questionBytes.size)
        }

        val udpLen = 8 + dnsPayload.size
        val totalLen = 20 + udpLen
        val packet = ByteArray(totalLen)
        val buf = ByteBuffer.wrap(packet)
        buf.put(0x45.toByte())
        buf.put(0x00.toByte())
        buf.putShort(totalLen.toShort())
        buf.putShort(0x0001.toShort())
        buf.putShort(0x4000.toShort())
        buf.put(64.toByte())
        buf.put(17.toByte())
        buf.putShort(0.toShort())
        buf.put(srcIp)
        buf.put(dstIp)

        buf.putShort(srcPort.toShort())
        buf.putShort(dstPort.toShort())
        buf.putShort(udpLen.toShort())
        buf.putShort(0.toShort())
        buf.put(dnsPayload)
        return packet
    }

    private fun encodeDnsQuestion(domain: String): ByteArray {
        val labels = domain.split('.').filter { it.isNotEmpty() }
        val encoded = ArrayList<Byte>()
        for (label in labels) {
            encoded.add(label.length.toByte())
            label.toByteArray(Charsets.US_ASCII).forEach { encoded.add(it) }
        }
        encoded.add(0.toByte()) // terminator
        // QTYPE A (1), QCLASS IN (1)
        encoded.add(0.toByte())
        encoded.add(1.toByte())
        encoded.add(0.toByte())
        encoded.add(1.toByte())
        return encoded.toByteArray()
    }

    @Test
    fun `parses IPv6 UDP DNS query and builds valid NXDOMAIN IPv6 response`() {
        val questionBytes = encodeDnsQuestion("pornhub.com")
        val dnsPayload = ByteArray(12 + questionBytes.size).apply {
            this[0] = 0x5A
            this[1] = 0x19
            this[2] = 0x01
            this[3] = 0x00
            this[4] = 0x00
            this[5] = 0x01
            System.arraycopy(questionBytes, 0, this, 12, questionBytes.size)
        }
        val udpLen = 8 + dnsPayload.size
        val packet = ByteArray(40 + udpLen)
        val buf = ByteBuffer.wrap(packet)
        buf.put(0x60.toByte())
        buf.put(0x00.toByte())
        buf.putShort(0.toShort())
        buf.putShort(udpLen.toShort())
        buf.put(17.toByte())
        buf.put(64.toByte())
        val srcIp = ByteArray(16) { idx -> if (idx == 15) 1 else 0x20 }
        val dstIp = ByteArray(16) { idx -> if (idx == 15) 2 else 0x20 }
        buf.put(srcIp)
        buf.put(dstIp)
        buf.putShort(51000.toShort())
        buf.putShort(53.toShort())
        buf.putShort(udpLen.toShort())
        buf.putShort(0.toShort())
        buf.put(dnsPayload)

        val parsed = DnsPacketFilter.parseUdpDnsQuery(packet, packet.size)
        assertNotNull(parsed)
        assertEquals(6, parsed!!.ipVersion)
        assertEquals("pornhub.com", parsed.queriedDomain)

        val resp = DnsPacketFilter.buildBlockedDnsResponse(parsed)
        assertEquals(0x60, resp[0].toInt() and 0xF0)
        // Swapped last byte: src now ends with 2, dst now ends with 1
        assertEquals(2, resp[23].toInt() and 0xFF)
        assertEquals(1, resp[39].toInt() and 0xFF)
        // DNS RCODE = 3 (NXDOMAIN)
        assertEquals(3, resp[51].toInt() and 0x0F)
    }

    @Test
    fun `parses IPv6 UDP DNS query preceded by Hop-by-Hop and Routing extension headers`() {
        val questionBytes = encodeDnsQuestion("tiktok.com")
        val dnsPayload = ByteArray(12 + questionBytes.size).apply {
            this[0] = 0x2B
            this[1] = 0x11
            this[2] = 0x01
            this[3] = 0x00
            this[4] = 0x00
            this[5] = 0x01
            System.arraycopy(questionBytes, 0, this, 12, questionBytes.size)
        }
        val udpLen = 8 + dnsPayload.size
        val extHeadersLen = 8 + 8 // Hop-by-Hop (0) + Routing (43)
        val payloadLen = extHeadersLen + udpLen
        val packet = ByteArray(40 + payloadLen)
        val buf = ByteBuffer.wrap(packet)
        buf.put(0x60.toByte())
        buf.put(0x00.toByte())
        buf.putShort(0.toShort())
        buf.putShort(payloadLen.toShort())
        buf.put(0.toByte()) // Next Header = Hop-by-Hop (0)
        buf.put(64.toByte())
        buf.put(ByteArray(16) { idx -> if (idx == 15) 1 else 0x20 })
        buf.put(ByteArray(16) { idx -> if (idx == 15) 2 else 0x20 })
        // Hop-by-Hop extension header (8 bytes total, Hdr Ext Len = 0 -> (0 + 1) * 8 = 8)
        buf.put(43.toByte()) // Next Header = Routing (43)
        buf.put(0.toByte())
        buf.put(ByteArray(6))
        // Routing extension header (8 bytes total)
        buf.put(17.toByte()) // Next Header = UDP (17)
        buf.put(0.toByte())
        buf.put(ByteArray(6))
        // UDP + DNS
        buf.putShort(51234.toShort())
        buf.putShort(53.toShort())
        buf.putShort(udpLen.toShort())
        buf.putShort(0.toShort())
        buf.put(dnsPayload)

        val parsed = DnsPacketFilter.parseUdpDnsQuery(packet, packet.size)
        assertNotNull(parsed)
        assertEquals(6, parsed!!.ipVersion)
        assertEquals("tiktok.com", parsed.queriedDomain)
    }

    @Test
    fun `builds SafeSearch A response, empty HTTPS NOERROR, and resets IPv6 DoH probes`() {
        val questionBytes = encodeDnsQuestion("www.google.com")
        val dnsPayload = ByteArray(12 + questionBytes.size).apply {
            this[0] = 0x55
            this[1] = 0x66
            this[2] = 0x01
            this[5] = 0x01
            System.arraycopy(questionBytes, 0, this, 12, questionBytes.size)
        }
        assertEquals(DnsPacketFilter.DNS_TYPE_A, DnsPacketFilter.extractQuestionType(dnsPayload))

        val safeIp = byteArrayOf(216.toByte(), 239.toByte(), 38.toByte(), 120.toByte())
        val rewritten = DnsPacketFilter.buildAddressDnsPayload(dnsPayload, DnsPacketFilter.DNS_TYPE_A, listOf(safeIp))!!
        assertEquals(0x55, rewritten[0].toInt() and 0xFF)
        assertEquals(0x66, rewritten[1].toInt() and 0xFF)
        assertEquals(1, rewritten[7].toInt() and 0xFF) // ANCOUNT = 1
        assertEquals(0, rewritten[3].toInt() and 0x0F) // RCODE = NOERROR
        assertEquals(safeIp.toList(), rewritten.takeLast(4))

        val emptyHttps = DnsPacketFilter.buildEmptyNoErrorDnsPayload(dnsPayload)
        assertEquals(0, emptyHttps[7].toInt() and 0xFF) // ANCOUNT = 0
        assertEquals(0, emptyHttps[3].toInt() and 0x0F) // NOERROR

        // IPv6 TCP SYN to port 443 -> IPv6 TCP RST+ACK
        val synPacket = ByteArray(60).apply {
            this[0] = 0x60.toByte()
            this[5] = 20
            this[6] = 6 // TCP
            this[7] = 64
            this[23] = 1
            this[39] = 2
            this[40] = 0xC0.toByte()
            this[41] = 0x10
            this[42] = 0x01
            this[43] = 0xBB.toByte() // dstPort 443
            this[53] = 0x02 // SYN
        }
        val rst = DnsPacketFilter.buildTcpResetForBlockedProbe(
            packet = synPacket,
            length = synPacket.size,
            targetPorts = setOf(53, 443, 853)
        )
        assertNotNull(rst)
        assertEquals(0x14, rst!![53].toInt() and 0xFF) // RST + ACK
        assertEquals(443, ((rst[40].toInt() and 0xFF) shl 8) or (rst[41].toInt() and 0xFF))
    }
}
