package com.example.app.service.vpn

import java.io.Closeable
import java.io.IOException
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.channels.DatagramChannel
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.SocketChannel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

internal enum class RelayAccess { ALLOW, DROP }

/**
 * Passes the IPv4 traffic of allowed apps on to the internet while the VPN also holds apps whose
 * internet is blocked. Android gives a VPN raw packets, so TCP is ended here and continued over a
 * normal socket. Packets of every other app are dropped, exactly like a full internet block.
 *
 * [handle] runs on the thread that reads the tunnel; sockets are served by one own thread.
 */
internal class TunRelay(
    private val writePacket: (ByteArray) -> Unit,
    private val accessFor: (protocol: Int, app: InetSocketAddress, remote: InetSocketAddress) -> RelayAccess,
    private val protectTcp: (Socket) -> Unit = {},
    private val protectUdp: (DatagramSocket) -> Unit = {},
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L }
) : Closeable {

    private data class Flow(val appIp: Int, val appPort: Int, val remoteIp: Int, val remotePort: Int)

    private class Segment(val seq: Int, val length: Int, val packet: ByteArray)

    private val selector: Selector = Selector.open()
    private val connections = ConcurrentHashMap<Flow, Connection>()
    private val udpFlows = ConcurrentHashMap<Flow, UdpFlow>()
    private val pending = ConcurrentLinkedQueue<() -> Unit>()
    private val readBuffer = ByteBuffer.allocateDirect(MTU)

    @Volatile
    private var closed = false

    private val thread = Thread(::serve, "vpn-relay").apply {
        isDaemon = true
        start()
    }

    val openConnections: Int get() = connections.size

    override fun close() {
        closed = true
        selector.wakeup()
    }

    // ---- packets from apps ----

    fun handle(packet: ByteArray, length: Int) {
        if (closed || length < 28) return
        when ((packet[0].toInt() ushr 4) and 0x0F) {
            4 -> handleIpv4(packet, length)
            6 -> refuseIpv6(packet, length)
        }
    }

    /** Relayed apps get no IPv6 addresses from DNS, so this only ends hard-coded attempts quickly. */
    private fun refuseIpv6(packet: ByteArray, length: Int) {
        if (length < 60 || u8(packet, 6) != TCP) return
        val port = u16(packet, 42)
        val app = InetSocketAddress(InetAddress.getByAddress(packet.copyOfRange(8, 24)), u16(packet, 40))
        val remote = InetSocketAddress(InetAddress.getByAddress(packet.copyOfRange(24, 40)), port)
        if (u8(packet, 53) and (SYN or ACK) != SYN || accessFor(TCP, app, remote) != RelayAccess.ALLOW) return
        DnsPacketFilter.buildTcpResetForBlockedProbe(packet, length, setOf(port))?.let(writePacket)
    }

    private fun handleIpv4(packet: ByteArray, length: Int) {
        val header = (packet[0].toInt() and 0x0F) * 4
        val end = minOf(u16(packet, 2), length)
        val isFragment = u16(packet, 6) and 0x3FFF != 0
        if (header < 20 || isFragment || end < header + 8) return
        val flow = Flow(i32(packet, 12), u16(packet, header), i32(packet, 16), u16(packet, header + 2))
        when (u8(packet, 9)) {
            TCP -> if (end >= header + 20) handleTcp(flow, packet, header, end)
            UDP -> handleUdp(flow, packet, header, end)
        }
    }

    private fun handleTcp(flow: Flow, packet: ByteArray, tcp: Int, end: Int) {
        val seq = i32(packet, tcp + 4)
        val flags = u8(packet, tcp + 13)
        val data = tcp + (u8(packet, tcp + 12) ushr 4) * 4
        if (data < tcp + 20 || data > end) return
        val known = connections[flow]
        if (flags and SYN != 0 && flags and ACK == 0) {
            if (known != null) {
                if (known.isRepeatOfSyn(seq)) return
                known.drop()
            }
            if (!isAllowed(TCP, flow)) return
            if (connections.size >= MAX_CONNECTIONS) {
                writePacket(tcpPacket(flow, 0, seq + 1, RST or ACK, 0))
                return
            }
            open(flow, packet, tcp, data, seq)
            return
        }
        if (known != null) {
            known.onSegment(packet, tcp, data, end, seq, flags)
        } else if (flags and RST == 0 && isAllowed(TCP, flow)) {
            // Left over from before the tunnel was rebuilt: tell the app to connect again.
            val ack = seq + (end - data) + if (flags and FIN != 0) 1 else 0
            writePacket(tcpPacket(flow, if (flags and ACK != 0) i32(packet, tcp + 8) else 0, ack, RST or ACK, 0))
        }
    }

    private fun isAllowed(protocol: Int, flow: Flow): Boolean = accessFor(
        protocol,
        InetSocketAddress(address(flow.appIp), flow.appPort),
        InetSocketAddress(address(flow.remoteIp), flow.remotePort)
    ) == RelayAccess.ALLOW

    private fun open(flow: Flow, packet: ByteArray, tcp: Int, data: Int, seq: Int) {
        var mss = 536
        var scale = -1
        var option = tcp + 20
        while (option < data) {
            val kind = u8(packet, option)
            if (kind == 0) break
            if (kind == 1) { option++; continue }
            val size = if (option + 1 < data) u8(packet, option + 1) else 0
            if (size < 2 || option + size > data) break
            if (kind == 2 && size == 4) mss = u16(packet, option + 2)
            if (kind == 3 && size == 3) scale = u8(packet, option + 2).coerceAtMost(14)
            option += size
        }
        val connection = Connection(flow, seq + 1, mss.coerceIn(536, MTU - 40), scale, u16(packet, tcp + 14))
        connections[flow] = connection
        onServeThread { connection.connect() }
    }

    // ---- one TCP connection ----

    private inner class Connection(
        private val flow: Flow,
        private var rcvNxt: Int,
        private val mss: Int,
        private val peerScale: Int,
        private var peerWindow: Int
    ) {
        private val firstSeq = rcvNxt - 1
        private var sndNxt = (System.nanoTime() ushr 6).toInt()
        private var sndUna = sndNxt
        private val unacked = ArrayDeque<Segment>()
        private val toServer = ArrayDeque<ByteBuffer>()
        private var toServerBytes = 0
        private var channel: SocketChannel? = null
        private var key: SelectionKey? = null
        private var connected = false
        private var appFinished = false
        private var outputShut = false
        private var serverFinished = false
        private var readPaused = false
        private var ended = false
        private var duplicateAcks = 0
        private var retries = 0
        private var lastSentMs = nowMs()
        private var lastActiveMs = lastSentMs

        @Synchronized
        fun isRepeatOfSyn(seq: Int) = !ended && seq == firstSeq

        @Synchronized
        fun connect() {
            if (ended) return
            try {
                val socket = SocketChannel.open()
                channel = socket
                socket.configureBlocking(false)
                socket.socket().tcpNoDelay = true
                protectTcp(socket.socket())
                val done = socket.connect(InetSocketAddress(address(flow.remoteIp), flow.remotePort))
                key = socket.register(selector, if (done) 0 else SelectionKey.OP_CONNECT, this)
                if (done) onConnected()
            } catch (_: Exception) {
                abort()
            }
        }

        @Synchronized
        fun onReady() {
            val ready = key?.takeIf { it.isValid }?.readyOps() ?: return
            try {
                if (ready and SelectionKey.OP_CONNECT != 0 && channel?.finishConnect() == true) onConnected()
                if (ready and SelectionKey.OP_WRITE != 0) flushToServer()
                if (ready and SelectionKey.OP_READ != 0) readFromServer()
                updateInterest()
            } catch (_: IOException) {
                abort()
            }
        }

        private fun onConnected() {
            connected = true
            lastActiveMs = nowMs()
            val options = if (peerScale >= 0) {
                byteArrayOf(2, 4, ((MTU - 40) ushr 8).toByte(), (MTU - 40).toByte(), 1, 3, 3, 0)
            } else {
                byteArrayOf(2, 4, ((MTU - 40) ushr 8).toByte(), (MTU - 40).toByte())
            }
            send(SYN or ACK, options = options, length = 1)
            updateInterest()
        }

        @Synchronized
        fun onSegment(packet: ByteArray, tcp: Int, data: Int, end: Int, seq: Int, flags: Int) {
            if (ended) return
            if (flags and RST != 0) {
                if (seq - rcvNxt in 0..MAX_WINDOW) drop()
                return
            }
            if (!connected) return
            lastActiveMs = nowMs()
            if (flags and ACK != 0) onAck(i32(packet, tcp + 8), u16(packet, tcp + 14), end - data, flags)
            if (ended) return
            val length = end - data
            val finishes = flags and FIN != 0
            // A repeated SYN here means our answer got lost; the retry timer sends it again.
            if (length == 0 && !finishes) {
                // A keep-alive repeats the last byte's number and expects an answer.
                if (rcvNxt - seq == 1 && flags and SYN == 0) sendAck()
                return
            }
            val skip = rcvNxt - seq
            if (skip in 0..length) {
                val fresh = length - skip
                if (fresh > 0 && !appFinished) {
                    if (toServerBytes + fresh > MAX_WINDOW) {
                        sendAck()
                        return
                    }
                    try {
                        toServer(packet, data + skip, fresh)
                    } catch (_: IOException) {
                        abort()
                        return
                    }
                    rcvNxt += fresh
                }
                if (finishes && !appFinished) {
                    rcvNxt++
                    appFinished = true
                    shutOutputWhenFlushed()
                }
            }
            sendAck()
            endIfFinished()
        }

        private fun onAck(ack: Int, window: Int, length: Int, flags: Int) {
            val inFlight = sndNxt - sndUna
            val advanced = ack - sndUna
            if (advanced < 0 || advanced > inFlight) return
            val newWindow = if (peerScale > 0) window shl peerScale else window
            if (advanced > 0) {
                sndUna = ack
                while (unacked.isNotEmpty() && unacked.first().let { ack - (it.seq + it.length) >= 0 }) unacked.removeFirst()
                duplicateAcks = 0
                retries = 0
                lastSentMs = nowMs()
            } else if (inFlight > 0 && length == 0 && newWindow == peerWindow && flags and FIN == 0) {
                if (++duplicateAcks == 3) unacked.firstOrNull()?.let(::resend)
            }
            peerWindow = newWindow
            if (readPaused && mayRead()) {
                readPaused = false
                onServeThread { refresh() }
            }
            endIfFinished()
        }

        private fun toServer(packet: ByteArray, offset: Int, length: Int) {
            val bytes = ByteBuffer.wrap(packet, offset, length)
            if (toServer.isEmpty()) channel?.write(bytes)
            if (bytes.hasRemaining()) {
                toServerBytes += bytes.remaining()
                toServer.addLast(ByteBuffer.allocate(bytes.remaining()).apply { put(bytes); flip() })
                onServeThread { refresh() }
            }
        }

        private fun flushToServer() {
            val wasTight = toServerBytes > MAX_WINDOW / 2
            while (toServer.isNotEmpty()) {
                val next = toServer.first()
                toServerBytes -= channel?.write(next) ?: 0
                if (next.hasRemaining()) break
                toServer.removeFirst()
            }
            if (wasTight && toServerBytes <= MAX_WINDOW / 2) sendAck()
            shutOutputWhenFlushed()
        }

        private fun shutOutputWhenFlushed() {
            if (!appFinished || outputShut || toServer.isNotEmpty()) return
            outputShut = true
            runCatching { channel?.socket()?.shutdownOutput() }
        }

        private fun space(): Int = minOf(peerWindow, MAX_IN_FLIGHT) - (sndNxt - sndUna)

        private fun mayRead(): Boolean = space() >= minOf(mss, maxOf(peerWindow / 2, 1))

        private fun readFromServer() {
            repeat(READS_PER_TURN) {
                if (serverFinished) return
                if (!mayRead()) {
                    readPaused = true
                    return
                }
                readBuffer.clear()
                readBuffer.limit(minOf(space(), mss))
                val count = channel?.read(readBuffer) ?: return
                if (count == 0) return
                lastActiveMs = nowMs()
                if (count < 0) {
                    serverFinished = true
                    send(FIN or ACK, length = 1)
                    return
                }
                readBuffer.flip()
                send(ACK or PSH, payload = readBuffer, length = count)
            }
        }

        @Synchronized
        fun refresh() {
            if (!ended) runCatching { updateInterest() }
        }

        private fun updateInterest() {
            val current = key?.takeIf { it.isValid } ?: return
            current.interestOps(
                when {
                    !connected -> SelectionKey.OP_CONNECT
                    else -> (if (serverFinished || readPaused) 0 else SelectionKey.OP_READ) or
                        (if (toServer.isEmpty()) 0 else SelectionKey.OP_WRITE)
                }
            )
        }

        private fun window() = MAX_WINDOW - toServerBytes

        private fun send(flags: Int, options: ByteArray? = null, payload: ByteBuffer? = null, length: Int) {
            val packet = tcpPacket(flow, sndNxt, rcvNxt, flags, window(), options, payload)
            unacked.addLast(Segment(sndNxt, length, packet))
            sndNxt += length
            lastSentMs = nowMs()
            writePacket(packet)
        }

        private fun sendAck() = writePacket(tcpPacket(flow, sndNxt, rcvNxt, ACK, window()))

        private fun resend(segment: Segment) {
            // Only the acknowledgement and window have changed since the first try.
            putI32(segment.packet, 28, rcvNxt)
            putU16(segment.packet, 34, window())
            putTcpChecksum(segment.packet)
            lastSentMs = nowMs()
            writePacket(segment.packet)
        }

        /** Timers: lost packets, a closed receive window, and connections nobody uses any more. */
        @Synchronized
        fun onTick(now: Long) {
            if (ended) return
            val idle = now - lastActiveMs
            if (!connected) {
                if (idle > CONNECT_TIMEOUT_MS) abort()
                return
            }
            if (idle > IDLE_TIMEOUT_MS || ((serverFinished || appFinished) && idle > HALF_CLOSED_TIMEOUT_MS)) {
                abort()
                return
            }
            val sinceSent = now - lastSentMs
            if (unacked.isNotEmpty()) {
                if (sinceSent < RETRY_MS shl retries.coerceAtMost(4)) return
                if (++retries > MAX_RETRIES) abort() else unacked.take(RESEND_BATCH).forEach(::resend)
            } else if (readPaused && sinceSent > WINDOW_PROBE_MS) {
                // Repeating an old number makes the app's side answer with its current window.
                lastSentMs = now
                writePacket(tcpPacket(flow, sndNxt - 1, rcvNxt, ACK, window()))
            }
        }

        private fun endIfFinished() {
            if (appFinished && serverFinished && unacked.isEmpty() && toServer.isEmpty()) drop()
        }

        private fun abort() {
            if (ended) return
            writePacket(tcpPacket(flow, sndNxt, rcvNxt, RST or ACK, 0))
            drop()
        }

        @Synchronized
        fun drop() {
            if (ended) return
            ended = true
            connections.remove(flow, this)
            unacked.clear()
            toServer.clear()
            runCatching { key?.cancel() }
            runCatching { channel?.close() }
            // A closed channel keeps its file descriptor until the next select.
            selector.wakeup()
        }
    }

    // ---- UDP ----

    private inner class UdpFlow(val flow: Flow, val channel: DatagramChannel) {
        @Volatile
        var lastActiveMs = nowMs()

        fun onReady() {
            repeat(READS_PER_TURN) {
                readBuffer.clear()
                readBuffer.limit(MTU - 28)
                val count = try {
                    channel.read(readBuffer)
                } catch (_: IOException) {
                    end()
                    return
                }
                if (count <= 0) return
                lastActiveMs = nowMs()
                readBuffer.flip()
                writePacket(udpPacket(flow, readBuffer))
            }
        }

        fun end() {
            udpFlows.remove(flow, this)
            runCatching { channel.close() }
        }
    }

    private fun handleUdp(flow: Flow, packet: ByteArray, udp: Int, end: Int) {
        val known = udpFlows[flow]
        if (known == null && !isAllowed(UDP, flow)) return
        if (flow.remotePort == 443) {
            // Browsers use normal HTTPS at once when QUIC is refused.
            writePacket(portUnreachable(packet, udp))
            return
        }
        val target = known ?: openUdp(flow) ?: return
        target.lastActiveMs = nowMs()
        try {
            target.channel.write(ByteBuffer.wrap(packet, udp + 8, end - udp - 8))
        } catch (_: IOException) {
            target.end()
        }
    }

    private fun openUdp(flow: Flow): UdpFlow? {
        if (udpFlows.size >= MAX_UDP_FLOWS) udpFlows.values.minByOrNull { it.lastActiveMs }?.end()
        var channel: DatagramChannel? = null
        return try {
            channel = DatagramChannel.open()
            channel.configureBlocking(false)
            protectUdp(channel.socket())
            channel.connect(InetSocketAddress(address(flow.remoteIp), flow.remotePort))
            val opened = UdpFlow(flow, channel)
            udpFlows[flow] = opened
            onServeThread { runCatching { opened.channel.register(selector, SelectionKey.OP_READ, opened) } }
            opened
        } catch (_: Exception) {
            runCatching { channel?.close() }
            null
        }
    }

    // ---- socket thread ----

    private fun onServeThread(action: () -> Unit) {
        pending.add(action)
        selector.wakeup()
    }

    private fun serve() {
        var lastTickMs = nowMs()
        try {
            while (!closed) {
                selector.select(if (connections.isEmpty() && udpFlows.isEmpty()) IDLE_SELECT_MS else TICK_MS)
                if (closed) break
                while (true) (pending.poll() ?: break).invoke()
                val keys = selector.selectedKeys().iterator()
                while (keys.hasNext()) {
                    val key = keys.next()
                    keys.remove()
                    when (val target = key.attachment()) {
                        is Connection -> target.onReady()
                        is UdpFlow -> if (key.isValid) target.onReady()
                    }
                }
                val now = nowMs()
                if (now - lastTickMs >= TICK_MS) {
                    lastTickMs = now
                    connections.values.forEach { it.onTick(now) }
                    udpFlows.values.forEach { if (now - it.lastActiveMs > UDP_IDLE_MS) it.end() }
                }
            }
        } catch (_: IOException) {
            // The selector is gone; the connections are closed below.
        } finally {
            closed = true
            connections.values.forEach { it.drop() }
            udpFlows.values.forEach { it.end() }
            runCatching { selector.close() }
        }
    }

    // ---- packets to apps ----

    private fun tcpPacket(
        flow: Flow,
        seq: Int,
        ack: Int,
        flags: Int,
        window: Int,
        options: ByteArray? = null,
        payload: ByteBuffer? = null
    ): ByteArray {
        val header = 40 + (options?.size ?: 0)
        val packet = ByteArray(header + (payload?.remaining() ?: 0))
        putIpHeader(packet, flow, TCP)
        putU16(packet, 20, flow.remotePort)
        putU16(packet, 22, flow.appPort)
        putI32(packet, 24, seq)
        putI32(packet, 28, ack)
        packet[32] = ((header - 20) / 4 shl 4).toByte()
        packet[33] = flags.toByte()
        putU16(packet, 34, window)
        options?.copyInto(packet, 40)
        payload?.get(packet, header, payload.remaining())
        putTcpChecksum(packet)
        return packet
    }

    private fun udpPacket(flow: Flow, payload: ByteBuffer): ByteArray {
        val packet = ByteArray(28 + payload.remaining())
        putIpHeader(packet, flow, UDP)
        putU16(packet, 20, flow.remotePort)
        putU16(packet, 22, flow.appPort)
        putU16(packet, 24, packet.size - 20)
        payload.get(packet, 28, payload.remaining())
        val sum = transportChecksum(packet, UDP)
        putU16(packet, 26, if (sum == 0) 0xFFFF else sum)
        return packet
    }

    private fun portUnreachable(original: ByteArray, header: Int): ByteArray {
        val quoted = minOf(header + 8, original.size)
        val packet = ByteArray(28 + quoted)
        putIpHeader(packet, Flow(i32(original, 12), 0, i32(original, 16), 0), ICMP)
        packet[20] = 3
        packet[21] = 3
        original.copyInto(packet, 28, 0, quoted)
        putU16(packet, 22, fold(sum(packet, 20, packet.size, 0L)))
        return packet
    }

    private fun putIpHeader(packet: ByteArray, flow: Flow, protocol: Int) {
        packet[0] = 0x45
        putU16(packet, 2, packet.size)
        packet[6] = 0x40
        packet[8] = 64
        packet[9] = protocol.toByte()
        putI32(packet, 12, flow.remoteIp)
        putI32(packet, 16, flow.appIp)
        putU16(packet, 10, fold(sum(packet, 0, 20, 0L)))
    }

    private fun putTcpChecksum(packet: ByteArray) {
        putU16(packet, 36, 0)
        putU16(packet, 36, transportChecksum(packet, TCP))
    }

    private fun transportChecksum(packet: ByteArray, protocol: Int): Int =
        fold(sum(packet, 20, packet.size, sum(packet, 12, 20, (protocol + packet.size - 20).toLong())))

    internal companion object {
        const val TCP = 6
        const val UDP = 17
        const val MTU = 8_192
        private const val ICMP = 1
        private const val FIN = 0x01
        private const val SYN = 0x02
        private const val RST = 0x04
        private const val PSH = 0x08
        private const val ACK = 0x10

        private const val MAX_WINDOW = 65_535
        private const val MAX_IN_FLIGHT = 256 * 1024
        private const val MAX_CONNECTIONS = 512
        private const val MAX_UDP_FLOWS = 128
        private const val READS_PER_TURN = 16
        private const val RESEND_BATCH = 4
        private const val MAX_RETRIES = 8
        private const val RETRY_MS = 400L
        private const val WINDOW_PROBE_MS = 1_000L
        private const val TICK_MS = 250L
        private const val IDLE_SELECT_MS = 60_000L
        private const val CONNECT_TIMEOUT_MS = 20_000L
        private const val HALF_CLOSED_TIMEOUT_MS = 120_000L
        private const val IDLE_TIMEOUT_MS = 15 * 60_000L
        private const val UDP_IDLE_MS = 60_000L

        private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xFF
        private fun u16(b: ByteArray, i: Int) = (u8(b, i) shl 8) or u8(b, i + 1)
        private fun i32(b: ByteArray, i: Int) = (u16(b, i) shl 16) or u16(b, i + 2)
        private fun putU16(b: ByteArray, i: Int, v: Int) {
            b[i] = (v ushr 8).toByte()
            b[i + 1] = v.toByte()
        }
        private fun putI32(b: ByteArray, i: Int, v: Int) {
            putU16(b, i, v ushr 16)
            putU16(b, i + 2, v)
        }
        private fun address(ip: Int): InetAddress = ByteArray(4).let {
            putI32(it, 0, ip)
            InetAddress.getByAddress(it)
        }

        /** One's-complement sum of [from] until [to], starting on an even offset. */
        private fun sum(b: ByteArray, from: Int, to: Int, start: Long): Long {
            var total = start
            var i = from
            while (i + 1 < to) {
                total += u16(b, i)
                i += 2
            }
            if (i < to) total += u8(b, i) shl 8
            return total
        }
        private fun fold(sum: Long): Int {
            var value = sum
            while (value ushr 16 != 0L) value = (value and 0xFFFF) + (value ushr 16)
            return value.toInt().inv() and 0xFFFF
        }
    }
}
