package com.example.app.service.vpn

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TunRelayTest {
    private val fromRelay = LinkedBlockingQueue<ByteArray>()
    private var access = RelayAccess.ALLOW
    private var dropEvery = 0
    private var written = 0
    private val relay = TunRelay(
        writePacket = { packet ->
            synchronized(fromRelay) { written++ }
            if (dropEvery == 0 || written % dropEvery != 0) fromRelay.add(packet.copyOf())
        },
        accessFor = { _, _, _ -> access }
    )
    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))

    @After
    fun tearDown() {
        relay.close()
        server.close()
    }

    /** A small stand-in for the phone's own TCP: in-order receive, cumulative ACKs, go-back-N send. */
    private inner class App(val port: Int = server.localPort, var window: Int = 64_000, val appPort: Int = 40_001) {
        var seq = 1_000
        var ack = 0
        var peerWindow = 65_535
        val received = java.io.ByteArrayOutputStream()
        var finished = false
        var reset = false

        fun send(flags: Int, data: ByteArray = ByteArray(0), options: ByteArray = ByteArray(0), at: Int = seq) {
            val header = 40 + options.size
            val p = ByteArray(header + data.size)
            p[0] = 0x45; put16(p, 2, p.size); p[8] = 64; p[9] = 6
            byteArrayOf(10, 111, 222.toByte(), 1).copyInto(p, 12)
            byteArrayOf(127, 0, 0, 1).copyInto(p, 16)
            put16(p, 20, appPort); put16(p, 22, port)
            put32(p, 24, at); put32(p, 28, ack)
            p[32] = ((header - 20) / 4 shl 4).toByte(); p[33] = flags.toByte(); put16(p, 34, window)
            options.copyInto(p, 40); data.copyInto(p, header)
            relay.handle(p, p.size)
        }

        fun connect() {
            send(SYN, options = byteArrayOf(2, 4, 5, 0xB4.toByte(), 1, 3, 3, 0))
            var reply = next()
            while (reply != null && flagsOf(reply) and SYN == 0) reply = next()
            assertNotNull("no answer to SYN", reply)
            assertEquals(SYN or ACK, flagsOf(reply!!))
            assertChecksums(reply)
            seq++
            assertEquals(seq, get32(reply, 28))
            ack = get32(reply, 24) + 1
            send(ACK)
        }

        /** Handles one packet; returns how far the relay has acknowledged us, or null when quiet. */
        fun step(waitMs: Long = 3_000): Int? {
            val p = next(waitMs) ?: return null
            assertChecksums(p)
            val flags = flagsOf(p)
            if (flags and RST != 0) { reset = true; return null }
            val start = 20 + (p[32].toInt() and 0xF0 ushr 4) * 4
            val size = p.size - start
            peerWindow = get16(p, 34)
            if (get32(p, 24) == ack) {
                received.write(p, start, size)
                ack += size
                if (flags and FIN != 0) { ack++; finished = true }
            }
            if (size > 0 || flags and FIN != 0) send(ACK)
            return get32(p, 28)
        }

        fun upload(data: ByteArray) {
            val base = seq
            var acked = 0
            var sent = 0
            while (acked < data.size) {
                while (sent < data.size && sent - acked < peerWindow - 1_460) {
                    val end = minOf(sent + 1_460, data.size)
                    send(ACK, data.copyOfRange(sent, end), at = base + sent)
                    sent = end
                }
                val reached = step(500)
                if (reached == null) { assertTrue("reset", !reset); sent = acked } else acked = maxOf(acked, reached - base)
            }
            seq = base + data.size
        }
    }

    private fun next(waitMs: Long = 3_000): ByteArray? = fromRelay.poll(waitMs, TimeUnit.MILLISECONDS)

    private fun echoServer() = thread(isDaemon = true) {
        server.accept().use { it.getInputStream().copyTo(it.getOutputStream()) }
    }

    private fun payload(size: Int) = ByteArray(size) { (it * 31 + it / 251).toByte() }

    private fun echoRoundTrip(size: Int, window: Int = 64_000) {
        echoServer()
        val app = App(window = window)
        app.connect()
        val data = payload(size)
        app.upload(data)
        app.send(FIN or ACK)
        app.seq++
        while (!app.finished) assertNotNull("stalled at ${app.received.size()} of $size", app.step(5_000))
        assertArrayEquals(data, app.received.toByteArray())
        val deadline = System.currentTimeMillis() + 2_000
        while (relay.openConnections > 0 && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertEquals(0, relay.openConnections)
    }

    @Test
    fun smallRequestAndAnswerPassUnchanged() = echoRoundTrip(700)

    @Test
    fun largeTransferPassesUnchanged() = echoRoundTrip(2_000_000)

    @Test
    fun smallReceiveWindowIsRespected() = echoRoundTrip(200_000, window = 3_000)

    @Test
    fun lostPacketsAreSentAgain() {
        dropEvery = 23
        echoRoundTrip(60_000)
    }

    @Test
    fun closedWindowReopensAndDataContinues() {
        val data = payload(400_000)
        thread(isDaemon = true) { server.accept().use { it.getOutputStream().write(data) } }
        val app = App()
        app.connect()
        while (app.received.size() < 10_000) assertNotNull(app.step())
        // The app stops reading, then opens its window again without the relay noticing.
        app.window = 0
        app.send(ACK)
        while (app.step(500) != null) Unit
        app.window = 64_000
        val probe = next(3_000)
        assertNotNull("no window probe", probe)
        app.send(ACK)
        while (!app.finished) assertNotNull(app.step(4_000))
        assertArrayEquals(data, app.received.toByteArray())
    }

    @Test
    fun refusedConnectionIsResetQuickly() {
        val closedPort = ServerSocket(0).use { it.localPort }
        App(port = closedPort).send(SYN)
        val reply = next(5_000)
        assertNotNull(reply)
        assertTrue(flagsOf(reply!!) and RST != 0)
    }

    @Test
    fun blockedAppGetsNoAnswerAtAll() {
        access = RelayAccess.DROP
        val app = App()
        app.send(SYN)
        app.send(ACK, payload(10))
        relay.handle(udp(5_000, payload(10)), 38)
        relay.handle(udp(443, payload(10)), 38)
        assertNull(next(400))
        assertEquals(0, relay.openConnections)
    }

    @Test
    fun connectionFromBeforeTheTunnelIsReset() {
        App().send(ACK, payload(20))
        assertTrue(flagsOf(next()!!) and RST != 0)
    }

    @Test
    fun repeatedSynDoesNotOpenASecondConnection() {
        echoServer()
        val app = App()
        app.send(SYN)
        app.send(SYN)
        assertEquals(1, relay.openConnections)
    }

    @Test
    fun appResetClosesTheConnection() {
        echoServer()
        val app = App()
        app.connect()
        app.send(RST)
        assertEquals(0, relay.openConnections)
    }

    @Test
    fun udpIsForwardedAndAnswered() {
        DatagramSocket(0, InetAddress.getByName("127.0.0.1")).use { peer ->
            peer.soTimeout = 3_000
            val question = udp(peer.localPort, payload(30))
            relay.handle(question, question.size)
            val incoming = DatagramPacket(ByteArray(100), 100)
            peer.receive(incoming)
            assertEquals(30, incoming.length)
            peer.send(DatagramPacket(payload(50), 50, incoming.socketAddress))
            val answer = next()!!
            assertEquals(17, answer[9].toInt())
            assertChecksums(answer)
            assertArrayEquals(payload(50), answer.copyOfRange(28, answer.size))
            assertEquals(40_002, get16(answer, 22))
        }
    }

    @Test
    fun quicIsRefusedSoBrowsersUseNormalHttps() {
        val question = udp(443, payload(30))
        relay.handle(question, question.size)
        val answer = next()!!
        assertEquals(1, answer[9].toInt())
        assertEquals(3, answer[20].toInt())
        assertEquals(3, answer[21].toInt())
        assertArrayEquals(question.copyOf(28), answer.copyOfRange(28, 56))
    }

    @Test
    fun onlyResolverTrafficSkipsTheRelay() {
        val resolvers = setOf(InetAddress.getByName("8.8.8.8"))
        fun packetTo(ip: String, port: Int) = udp(port, payload(4)).also {
            InetAddress.getByName(ip).address.copyInto(it, 16)
        }
        fun skips(ip: String, port: Int) = packetTo(ip, port).let { DnsPacketFilter.isForResolver(it, it.size, resolvers) }
        assertTrue(skips("93.184.216.34", 53))
        assertTrue(skips("93.184.216.34", 853))
        assertTrue(skips("8.8.8.8", 443))
        assertTrue(!skips("93.184.216.34", 443))
        assertTrue(!skips("8.8.8.8", 80))
    }

    @Test
    fun damagedPacketsAreIgnored() {
        val random = java.util.Random(7)
        repeat(20_000) {
            val junk = ByteArray(random.nextInt(90)).also(random::nextBytes)
            if (junk.isNotEmpty()) junk[0] = if (it % 2 == 0) 0x45 else 0x60
            if (junk.size > 9 && it % 3 == 0) junk[9] = 6
            // Never let the noise open real connections.
            access = RelayAccess.DROP
            relay.handle(junk, junk.size)
        }
        access = RelayAccess.ALLOW
        echoRoundTrip(1_000)
    }

    private fun udp(port: Int, data: ByteArray): ByteArray {
        val p = ByteArray(28 + data.size)
        p[0] = 0x45; put16(p, 2, p.size); p[8] = 64; p[9] = 17
        byteArrayOf(10, 111, 222.toByte(), 1).copyInto(p, 12)
        byteArrayOf(127, 0, 0, 1).copyInto(p, 16)
        put16(p, 20, 40_002); put16(p, 22, port); put16(p, 24, 8 + data.size)
        data.copyInto(p, 28)
        return p
    }

    private fun assertChecksums(p: ByteArray) {
        assertEquals("ip checksum", 0xFFFF, onesSum(p, 0, 20, 0))
        assertEquals("checksum", 0xFFFF, onesSum(p, 20, p.size, onesSum(p, 12, 20, p[9].toInt() + p.size - 20)))
        assertEquals(p.size, get16(p, 2))
    }

    private fun onesSum(p: ByteArray, from: Int, to: Int, start: Int): Int {
        var sum = start.toLong()
        for (i in from until to) sum += (p[i].toLong() and 0xFF) shl if ((i - from) % 2 == 0) 8 else 0
        while (sum > 0xFFFF) sum = (sum and 0xFFFF) + (sum shr 16)
        return sum.toInt()
    }

    private companion object {
        const val FIN = 1
        const val SYN = 2
        const val RST = 4
        const val ACK = 16
        fun flagsOf(p: ByteArray) = p[33].toInt() and 0x1F and 8.inv()
        fun get16(p: ByteArray, i: Int) = (p[i].toInt() and 0xFF shl 8) or (p[i + 1].toInt() and 0xFF)
        fun get32(p: ByteArray, i: Int) = (get16(p, i) shl 16) or get16(p, i + 2)
        fun put16(p: ByteArray, i: Int, v: Int) { p[i] = (v shr 8).toByte(); p[i + 1] = v.toByte() }
        fun put32(p: ByteArray, i: Int, v: Int) { put16(p, i, v ushr 16); put16(p, i + 2, v) }
    }
}
