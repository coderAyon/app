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
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import androidx.annotation.RequiresApi
import com.example.app.GuardianApplication
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.BlockedDomainsCatalog
import com.example.app.domain.model.ScheduleEvaluator
import com.example.app.domain.model.SecurityAlert
import com.example.app.domain.model.SecurityAlertType
import com.example.app.service.accessibility.BrowserGuardDetector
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
import kotlinx.coroutines.delay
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

    /** Browsers whose traffic is relayed while other apps have no internet; empty in the other modes. */
    @Volatile
    private var currentRelayedPackages: Set<String> = emptySet()

    @Volatile
    private var currentBlockAdultHeuristics: Boolean = true
    @Volatile
    private var lastWorkingUpstreamDns: Pair<Boolean, InetAddress>? = null
    private val tunWriteLock = Any()
    private val lastDomainAlertAt = ConcurrentHashMap<String, Long>()
    private val dnsResponseCache = ConcurrentHashMap<String, CachedDnsResponse>()
    private val localBinder = LocalBinder()
    private var networkCallbackRegistered: Boolean = false
    private val dnsCacheResetCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            dnsResponseCache.clear()
            lastWorkingUpstreamDns = null
        }

        override fun onLost(network: Network) {
            dnsResponseCache.clear()
            lastWorkingUpstreamDns = null
        }
    }

    private data class CachedDnsResponse(
        val payload: ByteArray,
        val expiresAtElapsedMs: Long
    )

    private data class CachedIpList(
        val addresses: List<ByteArray>,
        val expiresAtElapsedMs: Long
    )

    private val safeSearchIpCache = ConcurrentHashMap<String, CachedIpList>()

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
            val generation = vpnBindGeneration
            val app = application as? GuardianApplication
            val prefs = app?.container?.preferences
            if (prefs == null || !prefs.isLocalProtectionDevice() || !prefs.isProtectionEnabled()) {
                synchronized(vpnBindLock) {
                    desiredConfig = null
                }
                serviceScope.launch(vpnDispatcher) {
                    stopVpnTunnelLocked()
                    stopSelf()
                }
                return START_NOT_STICKY
            }
            serviceScope.launch(vpnDispatcher) {
                val policy = app.container.policyDao.getPolicy()?.toDomain()
                if (policy == null || !policy.protectionEnabled || !prefs.isLocalProtectionDevice()) {
                    establishOrRebuildTunnelLocked(emptySet(), emptySet(), false, generation)
                    stopSelf()
                    return@launch
                }
                val todayUsage = app.container.dailyUsageDao.getByDate(AppPreferences.todayDateKey())
                val scheduleState = ScheduleEvaluator.evaluate(policy.schedules, System.currentTimeMillis())
                val packages = policy.effectiveInternetBlockedPackages()
                val domains = policy.effectiveBlockedDomains(
                    dailyReelsCount = todayUsage?.dailyReelsCount ?: 0,
                    scheduleStudyActive = scheduleState.isStudyModeActive,
                    perAppReelsCount = todayUsage?.perAppReelsMap().orEmpty()
                )
                establishOrRebuildTunnelLocked(packages, domains, policy.blockAdultDomains, generation)
            }
            return START_STICKY
        }

        when (intent.action) {
            ACTION_STOP -> {
                stopTunnelAndSelf()
                return START_NOT_STICKY
            }
            ACTION_START_OR_UPDATE -> {
                synchronized(vpnBindLock) {
                    val config = desiredConfig
                    if (config == null) stopTunnelAndSelf() else applyConfigAsync(config)
                }
            }
        }
        return START_STICKY
    }

    private fun applyConfigAsync(config: DesiredVpnConfig) {
        val generation = vpnBindGeneration
        serviceScope.launch(vpnDispatcher) {
            establishOrRebuildTunnelLocked(
                config.blockedPackages,
                config.blockedDomains,
                config.blockAdultHeuristics,
                generation
            )
        }
    }

    private fun stopTunnelAndSelf() {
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
        blockAdultHeuristics: Boolean,
        generation: Long,
        repairAttempt: Int = 0
    ): Unit = synchronized(tunWriteLock) {
        // A stop invalidates work queued by an earlier bind or service restart.
        if (generation != vpnBindGeneration) return
        val app = application as? GuardianApplication
        val prefs = app?.container?.preferences
        if (prefs == null ||
            !prefs.isLocalProtectionDevice() ||
            !prefs.isProtectionEnabled()
        ) {
            stopVpnTunnelLocked()
            stopSelf()
            return
        }
        val installedPackages = filterInstalledPackages(requestedPackages)
        // One VPN has to do both jobs. Blocked apps lose their internet and browsers keep a filtered one.
        // Older Android versions cannot tell which app sent a packet, so there the app block comes first.
        val relayedPackages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            installedPackages.isNotEmpty() && requestedDomains.isNotEmpty()
        ) {
            installedBrowsers() - installedPackages
        } else {
            emptySet()
        }
        val effectiveDomains = if (installedPackages.isNotEmpty() && relayedPackages.isEmpty()) emptySet() else requestedDomains
        val effectiveHeuristics = blockAdultHeuristics

        if (repairAttempt == 0 &&
            installedPackages == currentBlockedPackages &&
            relayedPackages == currentRelayedPackages &&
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

        // The old interface has to exist until the new one is up. Otherwise both get the name tun0, and
        // when Android 11 cleans up the old network it also switches the new interface off.
        val previous = runCatching { vpnInterface?.dup() }.getOrNull()
        tearDownInterfaceOnlyLocked()

        if (relayedPackages.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startBlockAndFilterModeLocked(installedPackages, relayedPackages, effectiveDomains, blockAdultHeuristics)
        } else if (installedPackages.isNotEmpty()) {
            startPerAppSinkholeModeLocked(installedPackages, blockAdultHeuristics)
        } else if (effectiveDomains.isNotEmpty()) {
            startDnsShieldModeLocked(effectiveDomains, blockAdultHeuristics)
        } else {
            stopVpnTunnelLocked()
            stopSelf()
        }
        runCatching { previous?.close() }

        val tun = vpnInterface
        if (tun != null && repairAttempt < MAX_TUNNEL_REPAIRS) {
            serviceScope.launch(vpnDispatcher) {
                delay(TUNNEL_CHECK_DELAY_MS)
                if (vpnInterface === tun && !isTunnelUp()) {
                    establishOrRebuildTunnelLocked(
                        requestedPackages, requestedDomains, blockAdultHeuristics, generation, repairAttempt + 1
                    )
                }
            }
        }
    }

    /** False when Android switched the interface off although the VPN still counts as connected. */
    private fun isTunnelUp(): Boolean = runCatching {
        java.net.NetworkInterface.getNetworkInterfaces().asSequence()
            .filter { nic -> nic.inetAddresses.asSequence().any { it.hostAddress == VIRTUAL_CLIENT_IP } }
            .any { it.isUp }
    }.getOrDefault(true)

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

    @Suppress("DEPRECATION")
    private fun installedBrowsers(): Set<String> {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return runCatching { packageManager.queryIntentActivities(launcher, 0) }.getOrDefault(emptyList())
            .mapNotNull { it.activityInfo?.packageName }
            .filterTo(LinkedHashSet()) { it != packageName && BrowserGuardDetector.isBrowserOrSearchPackage(it) }
    }

    /**
     * Holds the blocked apps and the browsers in one tunnel: packets of blocked apps are dropped, browsers get
     * filtered DNS and a relayed connection. All other apps stay outside the tunnel and keep their full speed.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun startBlockAndFilterModeLocked(
        blockedPackages: Set<String>,
        relayedPackages: Set<String>,
        requestedDomains: Set<String>,
        blockAdultHeuristics: Boolean
    ) {
        val builder = Builder()
            .setSession("ShieldGuard Firewall & Web Shield")
            .setMtu(TunRelay.MTU)
            .addAddress("10.111.222.1", 30)
            .addRoute("0.0.0.0", 0)
            .addDnsServer(VIRTUAL_DNS_IP)
            .setMetered(false)
        runCatching {
            builder.addAddress(VIRTUAL_IPV6_CLIENT, 64)
            builder.addRoute("::", 0)
        }
        fun allow(packages: Set<String>) = packages.filterTo(LinkedHashSet()) { pkg ->
            runCatching { builder.addAllowedApplication(pkg) }.isSuccess
        }
        val blocked = allow(blockedPackages)
        val relayed = allow(relayedPackages)
        fun uidsOf(packages: Set<String>) = packages.mapNotNullTo(HashSet()) { pkg ->
            runCatching { packageManager.getApplicationInfo(pkg, 0).uid }.getOrNull()
        }
        val blockedUids = uidsOf(blocked)
        val relayedUids = uidsOf(relayed) - blockedUids
        val connectivity = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val tun = if (blocked.isEmpty() || relayedUids.isEmpty() || connectivity == null) {
            null
        } else {
            runCatching { builder.establish() }.getOrNull()
        }
        if (tun == null || connectivity == null) {
            startPerAppSinkholeModeLocked(blockedPackages, blockAdultHeuristics)
            return
        }
        val blockedAppDomains = blocked.flatMapTo(HashSet()) { BlockedDomainsCatalog.domainsForPackage(it) }
        startFilterLoopLocked(tun, blocked, relayed, requestedDomains, blockAdultHeuristics, blockedAppDomains) { write ->
            TunRelay(
                writePacket = write,
                // An unknown sender may be a blocked app, so only a confirmed browser gets through.
                accessFor = { protocol, app, remote ->
                    val uid = runCatching { connectivity.getConnectionOwnerUid(protocol, app, remote) }.getOrDefault(-1)
                    if (uid in relayedUids) RelayAccess.ALLOW else RelayAccess.DROP
                },
                protectTcp = { protect(it) },
                protectUdp = { protect(it) }
            )
        }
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
        currentRelayedPackages = emptySet()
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
                    if (!awaitTunReadable(tun)) continue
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
        // Route IPv4 + IPv6 virtual DNS AND known public DNS/DoH resolvers through TUN so Chrome Secure DNS
        // and carrier IPv6 DNS cannot bypass ShieldGuard SafeSearch and adult domain filtering.
        val builder = Builder()
            .setSession("ShieldGuard DNS & Web Shield")
            .setMtu(1500)
            .addAddress("10.111.222.1", 30)
            .addDnsServer(VIRTUAL_DNS_IP)
            .addRoute(VIRTUAL_DNS_IP, 32)
            .addAddress(VIRTUAL_IPV6_CLIENT, 64)
            .addDnsServer(VIRTUAL_DNS_IPV6)
            .addRoute(VIRTUAL_DNS_IPV6, 128)
        for (ip in BYPASS_RESOLVER_IPV4) {
            runCatching { builder.addRoute(ip, 32) }
        }
        for (ip6 in BYPASS_RESOLVER_IPV6) {
            runCatching { builder.addRoute(ip6, 128) }
        }

        runCatching { builder.addDisallowedApplication(packageName) }

        val tun = runCatching { builder.establish() }.getOrNull()
        if (tun == null) {
            stopVpnTunnelLocked()
            stopSelf()
            return
        }
        startFilterLoopLocked(tun, emptySet(), emptySet(), requestedDomains, blockAdultHeuristics)
    }

    /** Answers DNS from the tunnel. With a relay, everything that is not DNS is handed to it. */
    private fun startFilterLoopLocked(
        tun: ParcelFileDescriptor,
        blockedPackages: Set<String>,
        relayedPackages: Set<String>,
        requestedDomains: Set<String>,
        blockAdultHeuristics: Boolean,
        unreportedDomains: Set<String> = emptySet(),
        createRelay: ((write: (ByteArray) -> Unit) -> TunRelay)? = null
    ) {
        val channel = Channel<ParsedDnsPacket>(
            capacity = DNS_QUEUE_CAPACITY,
            onBufferOverflow = BufferOverflow.DROP_OLDEST
        )
        dnsChannel = channel

        vpnInterface = tun
        currentBlockedPackages = blockedPackages
        currentRelayedPackages = relayedPackages
        currentBlockedDomains = requestedDomains
        currentBlockAdultHeuristics = blockAdultHeuristics
        _blockedPackagesFlow.value = blockedPackages
        _blockedDomainsFlow.value = requestedDomains
        _isVpnRunning.value = true

        packetLoopJob = serviceScope.launch {
            val buffer = ByteArray(32_767)
            val input = FileInputStream(tun.fileDescriptor)
            val output = FileOutputStream(tun.fileDescriptor)
            val relay = createRelay?.invoke { packet -> writeToTun(tun, output, packet) }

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
                    if (!awaitTunReadable(tun)) continue
                    val readBytes = input.read(buffer)
                    if (readBytes < 0) break
                    if (readBytes == 0) continue

                    if (relay != null && !DnsPacketFilter.isForResolver(buffer, readBytes, RESOLVER_ADDRESSES)) {
                        relay.handle(buffer, readBytes)
                        continue
                    }

                    val tcpRst = DnsPacketFilter.buildTcpResetForBlockedProbe(
                        packet = buffer,
                        length = readBytes,
                        targetPorts = setOf(53, 443, 853)
                    )
                    if (tcpRst != null) {
                        writeToTun(tun, output, tcpRst)
                        continue
                    }

                    val parsed = DnsPacketFilter.parseUdpDnsQuery(buffer, readBytes) ?: continue
                    val normalizedHost = parsed.queriedDomain.trim().lowercase(Locale.ROOT).trimEnd('.')
                    val blockedByDynamic = currentBlockAdultHeuristics &&
                        dynamicBlockedDomains.any { d -> normalizedHost == d || normalizedHost.endsWith(".$d") }
                    if (blockedByDynamic || DnsPacketFilter.matchesBlockedDomain(
                            queriedDomain = parsed.queriedDomain,
                            blockedDomains = currentBlockedDomains,
                            blockAdultHeuristics = currentBlockAdultHeuristics
                        )
                    ) {
                        val responseBytes = DnsPacketFilter.buildBlockedDnsResponse(parsed)
                        writeToTun(tun, output, responseBytes)
                        // A blocked app keeps asking for its own servers; that is not a website visit.
                        val isBlockedAppTraffic = unreportedDomains.any { normalizedHost == it || normalizedHost.endsWith(".$it") }
                        if (!isBlockedAppTraffic) reportBlockedDomainAttempt(parsed.queriedDomain)
                    } else {
                        channel.trySend(parsed)
                    }
                }
            } catch (_: IOException) {
                // Expected on interface teardown
            } finally {
                relay?.close()
                channel.close()
                workers.forEach { it.cancel() }
                runCatching { input.close() }
                synchronized(tunWriteLock) {
                    runCatching { output.close() }
                }
            }
        }
    }

    /**
     * The TUN descriptor is non-blocking, so read() returns 0 at once when idle. Sleep in poll() instead of
     * spinning a CPU core; the timeout lets the loop notice a teardown.
     */
    private fun awaitTunReadable(tun: ParcelFileDescriptor): Boolean {
        val pollFd = StructPollfd().apply {
            fd = tun.fileDescriptor
            events = OsConstants.POLLIN.toShort()
        }
        return try {
            Os.poll(arrayOf(pollFd), TUN_POLL_TIMEOUT_MS) > 0
        } catch (e: ErrnoException) {
            if (e.errno == OsConstants.EINTR) false else throw IOException(e)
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
        if (currentRelayedPackages.isNotEmpty() &&
            DnsPacketFilter.extractQuestionType(parsed.dnsPayload) == DnsPacketFilter.DNS_TYPE_AAAA
        ) {
            // The relay speaks IPv4 only.
            return DnsPacketFilter.buildEmptyNoErrorDnsPayload(parsed.dnsPayload)
        }
        if (currentBlockAdultHeuristics) {
            resolveSafeSearchOverride(parsed)?.let { return it }
        }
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

        if (currentBlockAdultHeuristics) {
            // Route through SafeSearch-enforcing & adult-blocking family resolvers first when Safe Browsing is ON
            // and never fall back to unfiltered carrier/public DNS that would leak adult results or images.
            if (ipv4LinkDns.isNotEmpty() || ipv6LinkDns.isEmpty()) {
                runCatching { resolvers.add(InetAddress.getByName("185.228.168.10")) } // CleanBrowsing Adult Filter
                runCatching { resolvers.add(InetAddress.getByName("94.140.14.15")) }   // AdGuard Family
                runCatching { resolvers.add(InetAddress.getByName("208.67.222.123")) } // OpenDNS FamilyShield
                runCatching { resolvers.add(InetAddress.getByName("185.228.169.11")) }
                runCatching { resolvers.add(InetAddress.getByName("1.1.1.3")) }        // Cloudflare Family
                runCatching { resolvers.add(InetAddress.getByName("1.0.0.3")) }
            }
            if (ipv6LinkDns.isNotEmpty()) {
                runCatching { resolvers.add(InetAddress.getByName("2a0d:2a00:1::2")) }
                runCatching { resolvers.add(InetAddress.getByName("2606:4700:4700::1113")) }
                runCatching { resolvers.add(InetAddress.getByName("2606:4700:4700::1003")) }
            }
            // Fallback to link DNS at the tail for university/campus Wi-Fi blocking external UDP port 53
            ipv4LinkDns.forEach { resolvers.add(it) }
            ipv6LinkDns.forEach { resolvers.add(it) }
            val ordered = LinkedHashSet<InetAddress>()
            lastWorkingUpstreamDns
                ?.takeIf { it.first == currentBlockAdultHeuristics && !isVirtualOrLoopbackAddress(it.second) }
                ?.let { ordered.add(it.second) }
            ordered.addAll(resolvers)
            return ordered.toList()
        }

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

    private fun resolveSafeSearchOverride(parsed: ParsedDnsPacket): ByteArray? {
        val domain = parsed.queriedDomain.trim().lowercase(Locale.ROOT).trimEnd('.')
        val safeTargetHost = when {
            GOOGLE_SEARCH_DOMAIN_REGEX.matches(domain) -> "forcesafesearch.google.com"
            BING_SEARCH_DOMAIN_REGEX.matches(domain) -> "strict.bing.com"
            DUCKDUCKGO_DOMAIN_REGEX.matches(domain) -> "safe.duckduckgo.com"
            YANDEX_SEARCH_DOMAIN_REGEX.matches(domain) -> "familysearch.yandex.com"
            else -> return null
        }
        val qType = DnsPacketFilter.extractQuestionType(parsed.dnsPayload)
        if (qType == DnsPacketFilter.DNS_TYPE_HTTPS || qType == DnsPacketFilter.DNS_TYPE_SVCB) {
            // Force Chrome/browsers to use the rewritten A/AAAA SafeSearch VIP instead of HTTP/3 HTTPS hints.
            return DnsPacketFilter.buildEmptyNoErrorDnsPayload(parsed.dnsPayload)
        }
        if (qType != DnsPacketFilter.DNS_TYPE_A && qType != DnsPacketFilter.DNS_TYPE_AAAA) {
            return null
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        val cacheKey = "safesearch:$safeTargetHost:$qType"
        val cachedAddrs = safeSearchIpCache[cacheKey]?.takeIf { nowElapsed <= it.expiresAtElapsedMs }?.addresses
        val resolvedAddrs = cachedAddrs ?: querySafeSearchTargetAddresses(safeTargetHost, qType).also { found ->
            if (found.isNotEmpty()) {
                safeSearchIpCache[cacheKey] = CachedIpList(found, nowElapsed + 300_000L)
            }
        }
        if (resolvedAddrs.isNotEmpty()) {
            DnsPacketFilter.buildAddressDnsPayload(parsed.dnsPayload, qType, resolvedAddrs)?.let { return it }
        }
        if (qType == DnsPacketFilter.DNS_TYPE_AAAA) {
            // Avoid unfiltered IPv6 fallback if SafeSearch target only resolves on IPv4 on this network.
            return DnsPacketFilter.buildEmptyNoErrorDnsPayload(parsed.dnsPayload)
        }
        return null
    }

    private fun querySafeSearchTargetAddresses(host: String, qType: Int): List<ByteArray> {
        val wantIpv6 = qType == DnsPacketFilter.DNS_TYPE_AAAA
        val queried = buildSingleQuestionDnsQuery(host, qType) ?: return emptyList()
        val reply = forwardDnsUpstream(queried)
        val parsedAddresses = if (reply != null) parseAnswerAddressesFromDns(reply, wantIpv6) else emptyList()
        if (parsedAddresses.isNotEmpty()) return parsedAddresses
        if (!wantIpv6 && host == "forcesafesearch.google.com") {
            return listOf(byteArrayOf(216.toByte(), 239.toByte(), 38.toByte(), 120.toByte()))
        }
        return emptyList()
    }

    private fun buildSingleQuestionDnsQuery(domain: String, qType: Int): ByteArray? {
        val labels = domain.split('.').filter { it.isNotBlank() }
        if (labels.isEmpty()) return null
        val qBytesLen = labels.sumOf { 1 + it.length } + 1 + 4
        val packet = ByteArray(12 + qBytesLen)
        packet[0] = 0x13
        packet[1] = 0x37
        packet[2] = 0x01 // RD=1
        packet[5] = 0x01 // QDCOUNT=1
        var idx = 12
        for (label in labels) {
            val bytes = label.toByteArray(Charsets.US_ASCII)
            if (bytes.size > 63 || idx + 1 + bytes.size >= packet.size) return null
            packet[idx++] = bytes.size.toByte()
            System.arraycopy(bytes, 0, packet, idx, bytes.size)
            idx += bytes.size
        }
        packet[idx++] = 0
        packet[idx++] = ((qType ushr 8) and 0xFF).toByte()
        packet[idx++] = (qType and 0xFF).toByte()
        packet[idx++] = 0x00
        packet[idx] = 0x01 // CLASS IN
        return packet
    }

    private fun parseAnswerAddressesFromDns(dns: ByteArray, wantIpv6: Boolean): List<ByteArray> {
        if (dns.size < 12) return emptyList()
        val anCount = ((dns[6].toInt() and 0xFF) shl 8) or (dns[7].toInt() and 0xFF)
        if (anCount <= 0) return emptyList()
        var idx = skipDnsName(dns, 12)
        if (idx < 0 || idx + 4 > dns.size) return emptyList()
        idx += 4 // QTYPE + QCLASS

        val targetType = if (wantIpv6) DnsPacketFilter.DNS_TYPE_AAAA else DnsPacketFilter.DNS_TYPE_A
        val targetLen = if (wantIpv6) 16 else 4
        val result = ArrayList<ByteArray>(2)
        var parsed = 0
        while (parsed < anCount && idx < dns.size) {
            parsed++
            idx = skipDnsName(dns, idx)
            if (idx < 0 || idx + 10 > dns.size) break
            val rrType = ((dns[idx].toInt() and 0xFF) shl 8) or (dns[idx + 1].toInt() and 0xFF)
            val rdLen = ((dns[idx + 8].toInt() and 0xFF) shl 8) or (dns[idx + 9].toInt() and 0xFF)
            idx += 10
            if (idx + rdLen > dns.size) break
            if (rrType == targetType && rdLen == targetLen) {
                result.add(dns.copyOfRange(idx, idx + rdLen))
            }
            idx += rdLen
        }
        return result
    }

    private fun skipDnsName(dns: ByteArray, startIdx: Int): Int {
        var idx = startIdx
        var steps = 0
        while (idx < dns.size && steps < 64) {
            steps++
            val len = dns[idx].toInt() and 0xFF
            if (len == 0) return idx + 1
            if ((len and 0xC0) != 0) return if (idx + 2 <= dns.size) idx + 2 else -1
            idx += 1 + len
        }
        return -1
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
                lastWorkingUpstreamDns = currentBlockAdultHeuristics to addr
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
        if (!BlockedDomainsCatalog.isWebsiteVisit(domain)) return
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
        safeSearchIpCache.clear()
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
        currentRelayedPackages = emptySet()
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
        synchronized(tunWriteLock) {
            runCatching { vpnInterface?.close() }
            vpnInterface = null
        }
        _blockedDomainsFlow.value = emptySet()
        _isVpnRunning.value = false
        stopForegroundCompat()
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
            if (activeServiceInstance === this) {
                vpnBindGeneration++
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

        private const val VIRTUAL_DNS_IP = "10.111.222.2"
        private const val VIRTUAL_IPV6_CLIENT = "fd00:1:fd00:1::1"
        private const val VIRTUAL_DNS_IPV6 = "fd00:1:fd00:1::2"
        private val BYPASS_RESOLVER_IPV4 = listOf(
            "8.8.8.8", "8.8.4.4", "1.1.1.1", "1.0.0.1", "9.9.9.9", "149.112.112.112"
        )
        private val BYPASS_RESOLVER_IPV6 = listOf(
            "2001:4860:4860::8888", "2001:4860:4860::8844",
            "2606:4700:4700::1111", "2606:4700:4700::1001",
            "2620:fe::fe", "2620:fe::9"
        )
        private val RESOLVER_ADDRESSES: Set<InetAddress> =
            (BYPASS_RESOLVER_IPV4 + BYPASS_RESOLVER_IPV6 + VIRTUAL_DNS_IP + VIRTUAL_DNS_IPV6)
                .mapTo(HashSet()) { InetAddress.getByName(it) }
        private val GOOGLE_SEARCH_DOMAIN_REGEX =
            Regex("""^(?:(?:www|images|video|encrypted|m)\.)?google\.(?:com|co\.[a-z]{2}|com\.[a-z]{2}|[a-z]{2})$""")
        private val BING_SEARCH_DOMAIN_REGEX =
            Regex("""^(?:(?:www|cn|m)\.)?bing\.com$""")
        private val DUCKDUCKGO_DOMAIN_REGEX =
            Regex("""^(?:(?:www|html|lite|m)\.)?duckduckgo\.com$""")
        private val YANDEX_SEARCH_DOMAIN_REGEX =
            Regex("""^(?:(?:www|m)\.)?yandex\.(?:com|ru)$""")
        private val dynamicBlockedDomains = ConcurrentHashMap.newKeySet<String>()

        fun blockAdultHostDynamically(host: String) {
            val clean = com.example.app.domain.model.BlockedDomainsCatalog.normalizeDomain(host)
            if (clean.isBlank()) return
            dynamicBlockedDomains.add(clean)
            activeServiceInstance?.let { service ->
                service.dnsResponseCache.keys
                    .filter { key ->
                        val domainPart = key.substringBefore(':')
                        domainPart == clean || domainPart.endsWith(".$clean")
                    }
                    .forEach { service.dnsResponseCache.remove(it) }
            }
        }
        private val LEGACY_CHANNEL_IDS = listOf(
            "shieldguard_vpn_channel",
            "system_net_sync_v2"
        )
        private const val NOTIFICATION_ID = 4202
        private const val DOMAIN_ALERT_COOLDOWN_MS = 120_000L
        private const val TUN_POLL_TIMEOUT_MS = 2_000
        private const val DNS_QUEUE_CAPACITY = 256
        private const val VIRTUAL_CLIENT_IP = "10.111.222.1"
        private const val TUNNEL_CHECK_DELAY_MS = 800L
        private const val MAX_TUNNEL_REPAIRS = 2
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
                synchronized(vpnBindLock) {
                    if (!isVpnBinding && !isVpnBound) {
                        instance?.stopTunnelAndSelf()
                        return
                    }
                    isVpnBound = instance != null
                    isVpnBinding = false
                    activeServiceInstance = instance
                    val config = desiredConfig
                    if (config != null) instance?.applyConfigAsync(config) else instance?.stopTunnelAndSelf()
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
                    existing.applyConfigAsync(config)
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
                    }
                    runCatching { appCtx.startService(intent) }
                }
            }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            clearLegacyVpnNotifications(appCtx)
            synchronized(vpnBindLock) {
                vpnBindGeneration++
                desiredConfig = null
                if (isVpnBound || isVpnBinding) {
                    runCatching { appCtx.unbindService(vpnConnection) }
                }
                isVpnBound = false
                isVpnBinding = false
                activeServiceInstance?.stopTunnelAndSelf()
                activeServiceInstance = null
                runCatching {
                    appCtx.stopService(Intent(appCtx, SmartControlVpnService::class.java))
                }
            }
        }
    }
}
