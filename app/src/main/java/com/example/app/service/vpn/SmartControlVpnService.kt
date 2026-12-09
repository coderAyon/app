package com.example.app.service.vpn

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.VpnService
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import com.example.app.GuardianApplication
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.ScheduleEvaluator
import com.example.app.domain.model.SecurityAlert
import com.example.app.domain.model.SecurityAlertType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

class SmartControlVpnService : VpnService() {

    private val vpnExecutor = Executors.newSingleThreadExecutor()
    private val vpnDispatcher = vpnExecutor.asCoroutineDispatcher()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var vpnInterface: ParcelFileDescriptor? = null
    private var packetLoopJob: Job? = null
    private var dnsChannel: Channel<ParsedDnsPacket>? = null
    private val activeUpstreamSockets = Collections.synchronizedSet(HashSet<DatagramSocket>())

    @Volatile
    private var currentBlockedPackages: Set<String> = emptySet()

    @Volatile
    private var currentBlockedDomains: Set<String> = emptySet()

    @Volatile
    private var currentBlockAdultHeuristics: Boolean = true
    private val tunWriteLock = Any()
    private val lastDomainAlertAt = ConcurrentHashMap<String, Long>()
    private val dnsResponseCache = ConcurrentHashMap<String, CachedDnsResponse>()
    private val localBinder = LocalBinder()
    private var networkCallbackRegistered: Boolean = false
    private val dnsCacheResetCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            dnsResponseCache.clear()
        }

        override fun onLost(network: Network) {
            dnsResponseCache.clear()
        }
    }

    private data class CachedDnsResponse(
        val payload: ByteArray,
        val expiresAtElapsedMs: Long
    )

    inner class LocalBinder : Binder() {
        fun getService(): SmartControlVpnService = this@SmartControlVpnService
    }

    override fun onCreate() {
        super.onCreate()
        clearLegacyVpnNotifications(this)
        synchronized(vpnBindLock) {
            if (activeServiceInstance == null) {
                activeServiceInstance = this
            }
        }
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm != null && !networkCallbackRegistered) {
            runCatching {
                cm.registerDefaultNetworkCallback(dnsCacheResetCallback)
                networkCallbackRegistered = true
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? {
        if (intent?.action == ACTION_LOCAL_BIND) {
            return localBinder
        }
        return super.onBind(intent)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        clearLegacyVpnNotifications(this)
        if (intent == null || intent.action == SERVICE_INTERFACE) {
            serviceScope.launch(vpnDispatcher) {
                val app = application as? GuardianApplication
                val prefs = app?.container?.preferences
                val policy = app?.container?.policyDao?.getPolicy()?.toDomain()
                if (prefs == null || policy == null || !policy.protectionEnabled || prefs.getRole() != AppRole.CHILD || !prefs.isChildPaired()) {
                    stopVpnTunnelLocked()
                    stopSelf()
                    return@launch
                }
                val todayUsage = app.container.dailyUsageDao.getByDate(AppPreferences.todayDateKey())
                val scheduleState = ScheduleEvaluator.evaluate(policy.schedules, System.currentTimeMillis())
                val packages = policy.effectiveInternetBlockedPackages()
                val domains = policy.effectiveBlockedDomains(
                    dailyReelsCount = todayUsage?.dailyReelsCount ?: 0,
                    scheduleStudyActive = scheduleState.isStudyModeActive
                )
                val heuristics = policy.dnsFilterEnabled && policy.blockAdultDomains
                if (packages.isEmpty() && domains.isEmpty()) {
                    stopVpnTunnelLocked()
                    stopSelf()
                } else {
                    establishOrRebuildTunnelLocked(packages, domains, heuristics)
                }
            }
            return START_STICKY
        }

        when (intent.action) {
            ACTION_STOP -> {
                stopTunnelAndSelf()
                return START_NOT_STICKY
            }
            ACTION_START_OR_UPDATE -> {
                val packages = intent.getStringArrayListExtra(EXTRA_BLOCKED_PACKAGES)?.toSet() ?: emptySet()
                val domains = intent.getStringArrayListExtra(EXTRA_BLOCKED_DOMAINS)?.toSet() ?: emptySet()
                val adultHeuristics = intent.getBooleanExtra(EXTRA_BLOCK_ADULT_HEURISTICS, true)
                applyConfigAsync(packages, domains, adultHeuristics)
            }
        }
        return START_STICKY
    }

    internal fun applyConfigAsync(
        packages: Set<String>,
        domains: Set<String>,
        adultHeuristics: Boolean
    ) {
        val app = application as? GuardianApplication
        val prefs = app?.container?.preferences
        if (prefs == null ||
            prefs.getRole() != AppRole.CHILD ||
            !prefs.isChildPaired() ||
            !prefs.isProtectionEnabled() ||
            (packages.isEmpty() && domains.isEmpty())
        ) {
            stopTunnelAndSelf()
            return
        }
        serviceScope.launch(vpnDispatcher) {
            establishOrRebuildTunnelLocked(packages, domains, adultHeuristics)
        }
    }

    internal fun stopTunnelAndSelf() {
        // Close the TUN file descriptor immediately on the caller thread as well so
        // Android drops the status-bar VPN key icon right away during unlink races.
        synchronized(tunWriteLock) {
            runCatching { vpnInterface?.close() }
            vpnInterface = null
        }
        _isVpnRunning.value = false
        stopForegroundCompat()
        serviceScope.launch(vpnDispatcher) {
            stopVpnTunnelLocked()
            stopSelf()
        }
    }

    private fun establishOrRebuildTunnelLocked(
        requestedPackages: Set<String>,
        requestedDomains: Set<String>,
        blockAdultHeuristics: Boolean
    ) {
        val app = application as? GuardianApplication
        val prefs = app?.container?.preferences
        if (prefs == null ||
            prefs.getRole() != AppRole.CHILD ||
            !prefs.isChildPaired() ||
            !prefs.isProtectionEnabled()
        ) {
            stopVpnTunnelLocked()
            stopSelf()
            return
        }
        val installedPackages = filterInstalledPackages(requestedPackages)
        val effectiveDomains = if (installedPackages.isNotEmpty()) emptySet() else requestedDomains
        val effectiveHeuristics = blockAdultHeuristics

        if (installedPackages == currentBlockedPackages &&
            effectiveDomains == currentBlockedDomains &&
            effectiveHeuristics == currentBlockAdultHeuristics &&
            vpnInterface != null
        ) {
            return
        }

        if (prepare(this) != null) {
            stopVpnTunnelLocked()
            stopSelf()
            return
        }

        tearDownInterfaceOnlyLocked()

        if (installedPackages.isNotEmpty()) {
            startPerAppSinkholeModeLocked(installedPackages, blockAdultHeuristics)
        } else if (effectiveDomains.isNotEmpty()) {
            startDnsShieldModeLocked(effectiveDomains, blockAdultHeuristics)
        } else {
            stopVpnTunnelLocked()
            stopSelf()
        }
    }

    private fun filterInstalledPackages(requestedPackages: Set<String>): Set<String> {
        if (requestedPackages.isEmpty()) return emptySet()
        val pm = packageManager
        val result = LinkedHashSet<String>()
        for (pkg in requestedPackages) {
            if (pkg == packageName) continue
            runCatching { pm.getPackageInfo(pkg, 0) }.onSuccess { result.add(pkg) }
        }
        return result
    }

    private fun startPerAppSinkholeModeLocked(
        requestedPackages: Set<String>,
        blockAdultHeuristics: Boolean
    ) {
        val builder = Builder()
            .setSession("ShieldGuard Selective Firewall")
            .setMtu(1500)
            .addAddress("10.111.222.1", 30)
            .addRoute("0.0.0.0", 0)
            .addDnsServer("10.111.222.2")

        runCatching {
            builder.addAddress("fd00:1:fd00:1::1", 64)
            builder.addRoute("::", 0)
        }

        var addedCount = 0
        val effectiveSet = LinkedHashSet<String>()
        for (pkg in requestedPackages) {
            try {
                builder.addAllowedApplication(pkg)
                effectiveSet.add(pkg)
                addedCount++
            } catch (_: PackageManager.NameNotFoundException) {
                // App not installed on child device
            }
        }

        if (addedCount == 0) {
            stopVpnTunnelLocked()
            stopSelf()
            return
        }

        val tun = runCatching { builder.establish() }.getOrNull()
        if (tun == null) {
            stopVpnTunnelLocked()
            stopSelf()
            return
        }

        vpnInterface = tun
        currentBlockedPackages = effectiveSet
        currentBlockedDomains = emptySet()
        currentBlockAdultHeuristics = blockAdultHeuristics
        _blockedPackagesFlow.value = effectiveSet
        _blockedDomainsFlow.value = emptySet()
        _isVpnRunning.value = true

        packetLoopJob = serviceScope.launch {
            val buffer = ByteArray(32_767)
            val input = FileInputStream(tun.fileDescriptor)
            try {
                while (isActive && vpnInterface === tun) {
                    val readBytes = input.read(buffer)
                    if (readBytes < 0) break
                }
            } catch (_: IOException) {
                // Expected on interface teardown
            } finally {
                runCatching { input.close() }
            }
        }
    }

    private fun startDnsShieldModeLocked(
        requestedDomains: Set<String>,
        blockAdultHeuristics: Boolean
    ) {
        // Route ONLY virtual IPv4 DNS (10.111.222.2/32) through TUN so all app video/TCP/QUIC traffic
        // flows directly over Wi-Fi/Mobile at full native speed without IPv6 unrouted tunnel stalls.
        val builder = Builder()
            .setSession("ShieldGuard DNS & Web Shield")
            .setMtu(1500)
            .addAddress("10.111.222.1", 30)
            .addDnsServer(VIRTUAL_DNS_IP)
            .addRoute(VIRTUAL_DNS_IP, 32)

        runCatching { builder.addDisallowedApplication(packageName) }

        val tun = runCatching { builder.establish() }.getOrNull()
        if (tun == null) {
            stopVpnTunnelLocked()
            stopSelf()
            return
        }

        val channel = Channel<ParsedDnsPacket>(
            capacity = DNS_QUEUE_CAPACITY,
            onBufferOverflow = BufferOverflow.DROP_OLDEST
        )
        dnsChannel = channel

        vpnInterface = tun
        currentBlockedPackages = emptySet()
        currentBlockedDomains = requestedDomains
        currentBlockAdultHeuristics = blockAdultHeuristics
        _blockedPackagesFlow.value = emptySet()
        _blockedDomainsFlow.value = requestedDomains
        _isVpnRunning.value = true

        packetLoopJob = serviceScope.launch {
            val buffer = ByteArray(32_767)
            val input = FileInputStream(tun.fileDescriptor)
            val output = FileOutputStream(tun.fileDescriptor)

            val workers = List(DNS_WORKER_COUNT) {
                launch {
                    for (parsed in channel) {
                        if (!isActive || vpnInterface !== tun) break
                        val upstreamReply = resolveDnsFast(parsed)
                        if (upstreamReply != null && vpnInterface === tun) {
                            val wrapped = DnsPacketFilter.wrapDnsResponseInIpUdp(parsed, upstreamReply)
                            writeToTun(tun, output, wrapped)
                        }
                    }
                }
            }

            try {
                while (isActive && vpnInterface === tun) {
                    val readBytes = input.read(buffer)
                    if (readBytes < 0) break
                    if (readBytes == 0) continue

                    val tcpRst = DnsPacketFilter.buildTcpResetForBlockedProbe(buffer, readBytes)
                    if (tcpRst != null) {
                        writeToTun(tun, output, tcpRst)
                        continue
                    }

                    val parsed = DnsPacketFilter.parseUdpDnsQuery(buffer, readBytes) ?: continue
                    if (DnsPacketFilter.matchesBlockedDomain(
                            queriedDomain = parsed.queriedDomain,
                            blockedDomains = currentBlockedDomains,
                            blockAdultHeuristics = currentBlockAdultHeuristics
                        )
                    ) {
                        val responseBytes = DnsPacketFilter.buildBlockedDnsResponse(parsed)
                        writeToTun(tun, output, responseBytes)
                        reportBlockedDomainAttempt(parsed.queriedDomain)
                    } else {
                        channel.trySend(parsed)
                    }
                }
            } catch (_: IOException) {
                // Expected on interface teardown
            } finally {
                channel.close()
                workers.forEach { it.cancel() }
                runCatching { input.close() }
                synchronized(tunWriteLock) {
                    runCatching { output.close() }
                }
            }
        }
    }

    private fun writeToTun(tun: ParcelFileDescriptor, output: FileOutputStream, packet: ByteArray) {
        synchronized(tunWriteLock) {
            if (vpnInterface !== tun) return
            runCatching {
                output.write(packet)
            }
        }
    }

    private fun resolveDnsFast(parsed: ParsedDnsPacket): ByteArray? {
        val nowElapsed = SystemClock.elapsedRealtime()
        val cacheKey = buildDnsCacheKey(parsed)
        if (cacheKey != null) {
            val cached = dnsResponseCache[cacheKey]
            if (cached != null) {
                if (nowElapsed <= cached.expiresAtElapsedMs && cached.payload.size >= 12) {
                    val reply = cached.payload.copyOf()
                    if (parsed.dnsPayload.size >= 2) {
                        reply[0] = parsed.dnsPayload[0]
                        reply[1] = parsed.dnsPayload[1]
                    }
                    return reply
                } else {
                    dnsResponseCache.remove(cacheKey)
                }
            }
        }

        val upstreamReply = forwardDnsUpstream(parsed.dnsPayload) ?: return null
        if (cacheKey != null && isCacheableSuccessResponse(upstreamReply)) {
            if (dnsResponseCache.size > MAX_DNS_CACHE_ENTRIES) {
                pruneDnsCache(nowElapsed)
            }
            dnsResponseCache[cacheKey] = CachedDnsResponse(
                payload = upstreamReply.copyOf(),
                expiresAtElapsedMs = nowElapsed + DNS_CACHE_TTL_MS
            )
        }
        return upstreamReply
    }

    private fun buildDnsCacheKey(parsed: ParsedDnsPacket): String? {
        val payload = parsed.dnsPayload
        if (payload.size < 16) return null
        val qType = extractQuestionType(payload)
        return "${parsed.queriedDomain.lowercase(Locale.ROOT)}:$qType"
    }

    private fun extractQuestionType(dns: ByteArray): Int {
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
        return if (idx + 1 < dns.size) {
            ((dns[idx].toInt() and 0xFF) shl 8) or (dns[idx + 1].toInt() and 0xFF)
        } else {
            0
        }
    }

    private fun isCacheableSuccessResponse(resp: ByteArray): Boolean {
        if (resp.size < 12) return false
        val flags2 = resp[2].toInt() and 0xFF
        val flags3 = resp[3].toInt() and 0xFF
        val truncated = (flags2 and 0x02) != 0
        val rcode = flags3 and 0x0F
        return !truncated && rcode == 0
    }

    private fun pruneDnsCache(nowElapsed: Long) {
        val it = dnsResponseCache.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (nowElapsed > entry.value.expiresAtElapsedMs || dnsResponseCache.size > MAX_DNS_CACHE_ENTRIES) {
                it.remove()
            }
        }
    }

    private fun getPreferredUpstreamResolvers(): List<InetAddress> {
        val resolvers = LinkedHashSet<InetAddress>()
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        // Synchronous lookup is needed on the very first intercepted packet; activeNetwork may point
        // to our own VPN interface once started, so we scan non-VPN networks directly.
        @Suppress("DEPRECATION")
        val nonVpnDnsServers = cm?.allNetworks.orEmpty()
            .asSequence()
            .filter { net ->
                val caps = cm?.getNetworkCapabilities(net)
                caps != null &&
                    caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            }
            .flatMap { net -> cm?.getLinkProperties(net)?.dnsServers.orEmpty().asSequence() }
            .toList()
        val linkDns = if (nonVpnDnsServers.isNotEmpty()) {
            nonVpnDnsServers
        } else {
            cm?.activeNetwork?.let { cm.getLinkProperties(it)?.dnsServers }.orEmpty()
        }

        val ipv4LinkDns = linkDns.filterIsInstance<Inet4Address>()
            .filterNot { isVirtualOrLoopbackAddress(it) }
        val ipv6LinkDns = linkDns.filterNot { it is Inet4Address || isVirtualOrLoopbackAddress(it) }

        if (ipv4LinkDns.isNotEmpty()) {
            // Dual-stack / IPv4 network: carrier IPv4 DNS first, then public anycast, then IPv6
            ipv4LinkDns.forEach { resolvers.add(it) }
            runCatching { resolvers.add(InetAddress.getByName("1.1.1.1")) }
            runCatching { resolvers.add(InetAddress.getByName("8.8.8.8")) }
            runCatching { resolvers.add(InetAddress.getByName("9.9.9.9")) }
            ipv6LinkDns.forEach { resolvers.add(it) }
        } else if (ipv6LinkDns.isNotEmpty()) {
            // IPv6-only / NAT64 carrier network: prefer carrier IPv6 DNS immediately to avoid 2.7s IPv4 stalls
            ipv6LinkDns.forEach { resolvers.add(it) }
            runCatching { resolvers.add(InetAddress.getByName("1.1.1.1")) }
            runCatching { resolvers.add(InetAddress.getByName("8.8.8.8")) }
            runCatching { resolvers.add(InetAddress.getByName("9.9.9.9")) }
        } else {
            runCatching { resolvers.add(InetAddress.getByName("1.1.1.1")) }
            runCatching { resolvers.add(InetAddress.getByName("8.8.8.8")) }
            runCatching { resolvers.add(InetAddress.getByName("9.9.9.9")) }
        }

        return resolvers.toList()
    }

    private fun isVirtualOrLoopbackAddress(addr: InetAddress): Boolean {
        val host = addr.hostAddress ?: return true
        return addr.isLoopbackAddress ||
            addr.isAnyLocalAddress ||
            host == VIRTUAL_DNS_IP ||
            host == VIRTUAL_DNS_IPV6 ||
            host.startsWith("10.111.222.") ||
            host.startsWith("fd00:1:fd00:1:")
    }

    private fun forwardDnsUpstream(dnsQuery: ByteArray): ByteArray? {
        for (addr in getPreferredUpstreamResolvers()) {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket()
                activeUpstreamSockets.add(socket)
                protect(socket)
                socket.soTimeout = DNS_SOCKET_TIMEOUT_MS
                val reqPacket = DatagramPacket(dnsQuery, dnsQuery.size, addr, 53)
                socket.send(reqPacket)

                val respBuf = ByteArray(4096)
                val respPacket = DatagramPacket(respBuf, respBuf.size)
                socket.receive(respPacket)
                return respBuf.copyOf(respPacket.length)
            } catch (_: Exception) {
                // Try next upstream resolver immediately
            } finally {
                if (socket != null) {
                    activeUpstreamSockets.remove(socket)
                    runCatching { socket.close() }
                }
            }
        }
        return null
    }

    private fun reportBlockedDomainAttempt(domain: String) {
        val now = System.currentTimeMillis()
        val prev = lastDomainAlertAt[domain] ?: 0L
        if (now - prev < DOMAIN_ALERT_COOLDOWN_MS) return
        lastDomainAlertAt[domain] = now

        val app = application as? GuardianApplication ?: return
        val prefs = app.container.preferences
        if (!prefs.isChildPaired()) return
        val childId = prefs.getOrCreateChildDeviceId()
        serviceScope.launch {
            app.container.firebaseRepository.pushSecurityAlert(
                childDeviceId = childId,
                alert = SecurityAlert(
                    type = SecurityAlertType.WEBSITE_BLOCKED,
                    title = "Blocked Website Visit",
                    detail = "Browser attempt to reach $domain was blocked by ShieldGuard DNS",
                    timestamp = now
                )
            )
        }
    }

    private fun tearDownInterfaceOnlyLocked() {
        val oldInterface: ParcelFileDescriptor?
        synchronized(tunWriteLock) {
            oldInterface = vpnInterface
            vpnInterface = null
            runCatching { oldInterface?.close() }
        }
        dnsChannel?.close()
        dnsChannel = null
        dnsResponseCache.clear()
        synchronized(activeUpstreamSockets) {
            activeUpstreamSockets.forEach { sock -> runCatching { sock.close() } }
            activeUpstreamSockets.clear()
        }
        packetLoopJob?.cancel()
        packetLoopJob = null
    }

    private fun stopVpnTunnelLocked() {
        tearDownInterfaceOnlyLocked()
        currentBlockedPackages = emptySet()
        currentBlockedDomains = emptySet()
        _blockedPackagesFlow.value = emptySet()
        _blockedDomainsFlow.value = emptySet()
        _isVpnRunning.value = false
        stopForegroundCompat()
    }

    private fun stopForegroundCompat() {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        clearLegacyVpnNotifications(this)
    }

    override fun onRevoke() {
        val appCtx = applicationContext
        val shouldUnbind: Boolean
        synchronized(vpnBindLock) {
            vpnBindGeneration++
            desiredConfig = null
            shouldUnbind = isVpnBound || isVpnBinding
            isVpnBound = false
            isVpnBinding = false
            if (activeServiceInstance === this) {
                activeServiceInstance = null
            }
        }
        if (shouldUnbind) {
            runCatching { appCtx.unbindService(vpnConnection) }
        }
        serviceScope.launch(vpnDispatcher) {
            stopVpnTunnelLocked()
            stopSelf()
        }
        super.onRevoke()
    }

    override fun onDestroy() {
        if (networkCallbackRegistered) {
            networkCallbackRegistered = false
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            runCatching { cm?.unregisterNetworkCallback(dnsCacheResetCallback) }
        }
        synchronized(vpnBindLock) {
            vpnBindGeneration++
            if (activeServiceInstance === this) {
                activeServiceInstance = null
                isVpnBound = false
                isVpnBinding = false
            }
        }
        synchronized(tunWriteLock) {
            runCatching { vpnInterface?.close() }
            vpnInterface = null
        }
        dnsChannel?.close()
        synchronized(activeUpstreamSockets) {
            activeUpstreamSockets.forEach { sock -> runCatching { sock.close() } }
            activeUpstreamSockets.clear()
        }
        packetLoopJob?.cancel()
        _blockedPackagesFlow.value = emptySet()
        _blockedDomainsFlow.value = emptySet()
        _isVpnRunning.value = false
        stopForegroundCompat()
        serviceScope.cancel()
        vpnExecutor.shutdownNow()
        super.onDestroy()
    }

    private data class DesiredVpnConfig(
        val blockedPackages: Set<String>,
        val blockedDomains: Set<String>,
        val blockAdultHeuristics: Boolean
    )

    companion object {
        const val ACTION_START_OR_UPDATE = "com.example.app.vpn.START_OR_UPDATE"
        const val ACTION_STOP = "com.example.app.vpn.STOP"
        private const val ACTION_LOCAL_BIND = "com.example.app.vpn.LOCAL_BIND"
        const val EXTRA_BLOCKED_PACKAGES = "extra_blocked_packages"
        const val EXTRA_BLOCKED_DOMAINS = "extra_blocked_domains"
        const val EXTRA_BLOCK_ADULT_HEURISTICS = "extra_block_adult_heuristics"

        private const val VIRTUAL_DNS_IP = "10.111.222.2"
        private const val VIRTUAL_DNS_IPV6 = "fd00:1:fd00:1::2"
        private val LEGACY_CHANNEL_IDS = listOf(
            "shieldguard_vpn_channel",
            "system_net_sync_v2"
        )
        private const val NOTIFICATION_ID = 4202
        private const val DOMAIN_ALERT_COOLDOWN_MS = 120_000L
        private const val DNS_QUEUE_CAPACITY = 256
        private const val DNS_WORKER_COUNT = 24
        private const val DNS_SOCKET_TIMEOUT_MS = 900
        private const val DNS_CACHE_TTL_MS = 60_000L
        private const val MAX_DNS_CACHE_ENTRIES = 512

        private val vpnBindLock = Any()
        @Volatile
        private var isVpnBound = false
        @Volatile
        private var isVpnBinding = false
        @Volatile
        private var vpnBindGeneration = 0L
        @Volatile
        private var activeServiceInstance: SmartControlVpnService? = null
        @Volatile
        private var desiredConfig: DesiredVpnConfig? = null

        private val vpnConnection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                val instance = (service as? LocalBinder)?.getService()
                val config: DesiredVpnConfig?
                var stale = false
                synchronized(vpnBindLock) {
                    if (!isVpnBinding && !isVpnBound) {
                        stale = true
                        config = null
                    } else {
                        isVpnBound = instance != null
                        isVpnBinding = false
                        activeServiceInstance = instance
                        config = desiredConfig
                    }
                }
                if (stale) {
                    instance?.stopTunnelAndSelf()
                    return
                }
                if (instance != null && config != null &&
                    (config.blockedPackages.isNotEmpty() || config.blockedDomains.isNotEmpty())
                ) {
                    instance.applyConfigAsync(
                        packages = config.blockedPackages,
                        domains = config.blockedDomains,
                        adultHeuristics = config.blockAdultHeuristics
                    )
                } else {
                    instance?.stopTunnelAndSelf()
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                synchronized(vpnBindLock) {
                    isVpnBound = false
                    isVpnBinding = false
                    activeServiceInstance = null
                }
            }

            override fun onBindingDied(name: ComponentName?) {
                onServiceDisconnected(name)
            }

            override fun onNullBinding(name: ComponentName?) {
                onServiceDisconnected(name)
            }
        }

        private fun clearLegacyVpnNotifications(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            runCatching { manager.cancel(NOTIFICATION_ID) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                LEGACY_CHANNEL_IDS.forEach { channelId ->
                    runCatching { manager.deleteNotificationChannel(channelId) }
                }
            }
        }

        private val _isVpnRunning = MutableStateFlow(false)
        val isVpnRunning: StateFlow<Boolean> = _isVpnRunning.asStateFlow()

        private val _blockedPackagesFlow = MutableStateFlow<Set<String>>(emptySet())
        val blockedPackagesFlow: StateFlow<Set<String>> = _blockedPackagesFlow.asStateFlow()

        private val _blockedDomainsFlow = MutableStateFlow<Set<String>>(emptySet())
        val blockedDomainsFlow: StateFlow<Set<String>> = _blockedDomainsFlow.asStateFlow()

        fun startOrUpdate(
            context: Context,
            blockedPackages: Set<String>,
            blockedDomains: Set<String> = emptySet(),
            blockAdultHeuristics: Boolean = true
        ) {
            if (blockedPackages.isEmpty() && blockedDomains.isEmpty()) {
                stop(context)
                return
            }
            if (prepare(context) != null) return
            val appCtx = context.applicationContext
            clearLegacyVpnNotifications(appCtx)

            val config = DesiredVpnConfig(
                blockedPackages = blockedPackages.toSet(),
                blockedDomains = blockedDomains.toSet(),
                blockAdultHeuristics = blockAdultHeuristics
            )
            synchronized(vpnBindLock) {
                desiredConfig = config
                val existing = activeServiceInstance
                if (existing != null && isVpnBound) {
                    existing.applyConfigAsync(
                        packages = config.blockedPackages,
                        domains = config.blockedDomains,
                        adultHeuristics = config.blockAdultHeuristics
                    )
                    return
                }
                if (isVpnBinding) return
                vpnBindGeneration++

                val bindIntent = Intent(appCtx, SmartControlVpnService::class.java).apply {
                    action = ACTION_LOCAL_BIND
                }
                val bound = runCatching {
                    appCtx.bindService(
                        bindIntent,
                        vpnConnection,
                        Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT
                    )
                }.getOrDefault(false)
                if (bound) {
                    isVpnBinding = true
                } else {
                    val intent = Intent(appCtx, SmartControlVpnService::class.java).apply {
                        action = ACTION_START_OR_UPDATE
                        putStringArrayListExtra(EXTRA_BLOCKED_PACKAGES, ArrayList(config.blockedPackages))
                        putStringArrayListExtra(EXTRA_BLOCKED_DOMAINS, ArrayList(config.blockedDomains))
                        putExtra(EXTRA_BLOCK_ADULT_HEURISTICS, config.blockAdultHeuristics)
                    }
                    runCatching { appCtx.startService(intent) }
                }
            }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            clearLegacyVpnNotifications(appCtx)
            val svcToStop: SmartControlVpnService?
            synchronized(vpnBindLock) {
                vpnBindGeneration++
                desiredConfig = null
                if (isVpnBound || isVpnBinding) {
                    runCatching { appCtx.unbindService(vpnConnection) }
                }
                isVpnBound = false
                isVpnBinding = false
                svcToStop = activeServiceInstance
                activeServiceInstance = null
            }
            svcToStop?.stopTunnelAndSelf()
            runCatching {
                appCtx.stopService(Intent(appCtx, SmartControlVpnService::class.java))
            }
        }
    }
}
