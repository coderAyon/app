package com.example.app.service.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DnsPacketFilterRegressionTest {

    private fun buildIpv4TcpPacket(dstPort: Int, flags: Int, seq: Long): ByteArray {
        val pkt = ByteArray(40)
        pkt[0] = 0x45.toByte() // IPv4, IHL=5 (20 bytes)
        pkt[3] = 40.toByte()   // Total length = 40
        pkt[8] = 64.toByte()   // TTL
        pkt[9] = 6.toByte()    // Protocol = TCP
        // Src IP: 10.0.0.2
        pkt[12] = 10; pkt[13] = 0; pkt[14] = 0; pkt[15] = 2
        // Dst IP: 8.8.8.8
        pkt[16] = 8; pkt[17] = 8; pkt[18] = 8; pkt[19] = 8
        // Src Port: 54321 (0xD431)
        pkt[20] = 0xD4.toByte(); pkt[21] = 0x31.toByte()
        // Dst Port
        pkt[22] = ((dstPort ushr 8) and 0xFF).toByte()
        pkt[23] = (dstPort and 0xFF).toByte()
        // Seq
        pkt[24] = ((seq ushr 24) and 0xFF).toByte()
        pkt[25] = ((seq ushr 16) and 0xFF).toByte()
        pkt[26] = ((seq ushr 8) and 0xFF).toByte()
        pkt[27] = (seq and 0xFF).toByte()
        // Data offset = 5 (20 bytes TCP header)
        pkt[32] = 0x50.toByte()
        // TCP Flags
        pkt[33] = (flags and 0xFF).toByte()
        return pkt
    }

    @Test
    fun synthesizesTcpRstAckForDotAndTcpDnsSynProbes() {
        val seq = 0x11223344L
        val syn853 = buildIpv4TcpPacket(dstPort = 853, flags = 0x02, seq = seq)
        val rst = DnsPacketFilter.buildTcpResetForBlockedProbe(syn853, syn853.size)
        assertNotNull("DoT :853 SYN probe must produce RST+ACK response", rst)
        val r = rst!!
        assertEquals(40, r.size)
        // Swapped src/dst IP
        assertEquals(8, r[12].toInt() and 0xFF)
        assertEquals(10, r[16].toInt() and 0xFF)
        // Swapped ports (853 -> 54321)
        val srcPortOut = ((r[20].toInt() and 0xFF) shl 8) or (r[21].toInt() and 0xFF)
        val dstPortOut = ((r[22].toInt() and 0xFF) shl 8) or (r[23].toInt() and 0xFF)
        assertEquals(853, srcPortOut)
        assertEquals(54321, dstPortOut)
        // Flags = RST (0x04) | ACK (0x10) = 0x14
        assertEquals(0x14, r[33].toInt() and 0xFF)
        // AckNum = seq + 1
        val ackOut = ((r[28].toLong() and 0xFF) shl 24) or
            ((r[29].toLong() and 0xFF) shl 16) or
            ((r[30].toLong() and 0xFF) shl 8) or
            (r[31].toLong() and 0xFF)
        assertEquals(seq + 1L, ackOut)

        val syn53 = buildIpv4TcpPacket(dstPort = 53, flags = 0x02, seq = seq)
        assertNotNull("TCP DNS :53 SYN probe must produce RST+ACK", DnsPacketFilter.buildTcpResetForBlockedProbe(syn53, syn53.size))

        val syn443 = buildIpv4TcpPacket(dstPort = 443, flags = 0x02, seq = seq)
        assertNull("HTTPS :443 must not be reset by DNS probe helper", DnsPacketFilter.buildTcpResetForBlockedProbe(syn443, syn443.size))

        val ack853 = buildIpv4TcpPacket(dstPort = 853, flags = 0x10, seq = seq)
        assertNull("Non-SYN packet must return null", DnsPacketFilter.buildTcpResetForBlockedProbe(ack853, ack853.size))
    }
}
