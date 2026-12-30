package com.example.app.data.remote

import android.os.Handler
import android.os.Looper
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.ChildPresence
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class FirebasePresenceManager(private val preferences: AppPreferences) {

    private val lock = Any()

    @Volatile
    private var activeChildId: String? = null

    @Volatile
    private var connectedListener: ValueEventListener? = null

    @Volatile
    private var latestBatteryLevel: Int = -1

    @Volatile
    private var latestCharging: Boolean = false

    @Volatile
    private var latestAppPackage: String = ""

    @Volatile
    private var latestAppName: String = "Protected Idle"

    @Volatile
    private var pausedOfflineChildId: String? = null

    @Volatile
    private var serverTimeOffsetMs: Long = 0L

    @Volatile
    private var serverOffsetListener: ValueEventListener? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private var removalHeartbeatRunnable: Runnable? = null

    @Volatile
    private var activeParentStatusKey: String? = null

    @Volatile
    private var parentConnectedListener: ValueEventListener? = null

    private var parentRemovalHeartbeatRunnable: Runnable? = null

    private fun parentStatusKey(parentId: String): String = "parent_$parentId"

    fun currentServerTimeMs(): Long = System.currentTimeMillis() + serverTimeOffsetMs

    private fun ensureServerOffsetListener(db: DatabaseReference) {
        synchronized(lock) {
            if (serverOffsetListener != null) return
            val listener = object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    serverTimeOffsetMs = runCatching {
                        (snapshot.value as? Number)?.toLong() ?: 0L
                    }.getOrDefault(0L)
                }

                override fun onCancelled(error: DatabaseError) = Unit
            }
            serverOffsetListener = listener
            db.child(".info").child("serverTimeOffset").addValueEventListener(listener)
        }
    }

    /**
     * Android removes an app without telling it. So the moment the uninstall is allowed is noted here;
     * a temporary 2s heartbeat runs during the 3-minute window so uninstall is noticed in ~15s instead of ~2 min.
     */
    fun markRemovalStarted(childDeviceId: String) {
        if (childDeviceId.isBlank()) return
        val statusRef = rootRef()?.child("status")?.child(childDeviceId) ?: return
        preferences.setRemovalAllowedAtMs(System.currentTimeMillis())
        statusRef.updateChildren(
            mapOf(
                "removalStartedAt" to ServerValue.TIMESTAMP,
                "removalHeartbeatAt" to ServerValue.TIMESTAMP,
                "removalConfirmedAt" to null
            )
        )
        startRemovalHeartbeat(childDeviceId, statusRef)
        clearRemovalMarkLater(statusRef)
    }

    /**
     * Sent over the already-open RTDB WebSocket the instant the child confirms Uninstall / Clear Data,
     * allowing the Parent to remove the device in ~1-2 seconds before Android kills the process.
     */
    fun markRemovalConfirmed(childDeviceId: String) {
        if (childDeviceId.isBlank()) return
        stopRemovalHeartbeat()
        val statusRef = rootRef()?.child("status")?.child(childDeviceId) ?: return
        preferences.setRemovalAllowedAtMs(System.currentTimeMillis())
        statusRef.updateChildren(
            mapOf(
                "removalConfirmedAt" to ServerValue.TIMESTAMP,
                "online" to false,
                "lastSeen" to ServerValue.TIMESTAMP
            )
        )
    }

    private fun startRemovalHeartbeat(childDeviceId: String, statusRef: DatabaseReference) {
        stopRemovalHeartbeat()
        val task = object : Runnable {
            override fun run() {
                if (activeChildId != childDeviceId || pausedOfflineChildId == childDeviceId || !removalRunning()) {
                    stopRemovalHeartbeat()
                    return
                }
                statusRef.updateChildren(
                    mapOf(
                        "removalHeartbeatAt" to ServerValue.TIMESTAMP,
                        "lastSeen" to ServerValue.TIMESTAMP
                    )
                )
                mainHandler.postDelayed(this, ChildPresence.REMOVAL_HEARTBEAT_INTERVAL_MS)
            }
        }
        removalHeartbeatRunnable = task
        mainHandler.postDelayed(task, ChildPresence.REMOVAL_HEARTBEAT_INTERVAL_MS)
    }

    private fun stopRemovalHeartbeat() {
        removalHeartbeatRunnable?.let { mainHandler.removeCallbacks(it) }
        removalHeartbeatRunnable = null
    }

    /** Keeps `/status/parent_<id>` warm so uninstall signals go out immediately over the open RTDB socket. */
    fun startParentPresence(parentId: String) {
        if (parentId.isBlank()) return
        val db = rootRef() ?: return
        val key = parentStatusKey(parentId)
        synchronized(lock) {
            if (activeParentStatusKey == key && parentConnectedListener != null) {
                val statusRef = db.child("status").child(key)
                if (removalRunning()) {
                    startParentRemovalHeartbeat(key, statusRef)
                }
                return
            }
            stopParentPresenceLocked(db)
            activeParentStatusKey = key
            val connectedRef = db.child(".info").child("connected")
            val statusRef = db.child("status").child(key)
            val listener = object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val connected = snapshot.getValue(Boolean::class.java) ?: false
                    if (!connected || activeParentStatusKey != key) return
                    statusRef.onDisconnect().updateChildren(
                        mapOf(
                            "online" to false,
                            "lastSeen" to ServerValue.TIMESTAMP
                        )
                    )
                    if (removalRunning()) {
                        startParentRemovalHeartbeat(key, statusRef)
                        clearParentRemovalMarkLater(statusRef)
                    } else {
                        stopParentRemovalHeartbeat()
                        statusRef.updateChildren(
                            mapOf(
                                "removalStartedAt" to null,
                                "removalHeartbeatAt" to null,
                                "removalConfirmedAt" to null
                            )
                        )
                    }
                    statusRef.updateChildren(
                        mapOf(
                            "online" to true,
                            "lastSeen" to ServerValue.TIMESTAMP
                        )
                    )
                }

                override fun onCancelled(error: DatabaseError) = Unit
            }
            parentConnectedListener = listener
            connectedRef.addValueEventListener(listener)
        }
    }

    fun stopParentPresence() {
        val db = rootRef()
        synchronized(lock) {
            stopParentPresenceLocked(db)
        }
    }

    private fun stopParentPresenceLocked(db: DatabaseReference?) {
        stopParentRemovalHeartbeat()
        val prevKey = activeParentStatusKey
        val listener = parentConnectedListener
        if (db != null) {
            if (listener != null) {
                db.child(".info").child("connected").removeEventListener(listener)
            }
            if (!prevKey.isNullOrBlank()) {
                runCatching { db.child("status").child(prevKey).onDisconnect().cancel() }
            }
        }
        parentConnectedListener = null
        activeParentStatusKey = null
    }

    /** Marks the start of a PIN-authorized Parent uninstall and starts the temporary 2s heartbeat. */
    fun markParentRemovalStarted(parentId: String) {
        if (parentId.isBlank()) return
        val db = rootRef() ?: return
        val key = parentStatusKey(parentId)
        val statusRef = db.child("status").child(key)
        preferences.setRemovalAllowedAtMs(System.currentTimeMillis())
        statusRef.updateChildren(
            mapOf(
                "online" to true,
                "lastSeen" to ServerValue.TIMESTAMP,
                "removalStartedAt" to ServerValue.TIMESTAMP,
                "removalHeartbeatAt" to ServerValue.TIMESTAMP,
                "removalConfirmedAt" to null
            )
        )
        synchronized(lock) {
            if (activeParentStatusKey != key || parentConnectedListener == null) {
                startParentPresence(parentId)
            } else {
                startParentRemovalHeartbeat(key, statusRef)
            }
        }
        clearParentRemovalMarkLater(statusRef)
    }

    /** Sent over the open RTDB socket the instant Parent confirms Uninstall / Clear Data. */
    fun markParentRemovalConfirmed(parentId: String) {
        if (parentId.isBlank()) return
        stopParentRemovalHeartbeat()
        val statusRef = rootRef()?.child("status")?.child(parentStatusKey(parentId)) ?: return
        preferences.setRemovalAllowedAtMs(System.currentTimeMillis())
        statusRef.updateChildren(
            mapOf(
                "removalConfirmedAt" to ServerValue.TIMESTAMP,
                "online" to false,
                "lastSeen" to ServerValue.TIMESTAMP
            )
        )
    }

    private fun startParentRemovalHeartbeat(key: String, statusRef: DatabaseReference) {
        stopParentRemovalHeartbeat()
        val task = object : Runnable {
            override fun run() {
                if (activeParentStatusKey != key || !removalRunning()) {
                    stopParentRemovalHeartbeat()
                    return
                }
                statusRef.updateChildren(
                    mapOf(
                        "removalHeartbeatAt" to ServerValue.TIMESTAMP,
                        "lastSeen" to ServerValue.TIMESTAMP
                    )
                )
                mainHandler.postDelayed(this, ChildPresence.REMOVAL_HEARTBEAT_INTERVAL_MS)
            }
        }
        parentRemovalHeartbeatRunnable = task
        mainHandler.postDelayed(task, ChildPresence.REMOVAL_HEARTBEAT_INTERVAL_MS)
    }

    private fun stopParentRemovalHeartbeat() {
        parentRemovalHeartbeatRunnable?.let { mainHandler.removeCallbacks(it) }
        parentRemovalHeartbeatRunnable = null
    }

    private fun clearParentRemovalMarkLater(statusRef: DatabaseReference) {
        mainHandler.postDelayed({
            if (!removalRunning()) {
                stopParentRemovalHeartbeat()
                preferences.setRemovalAllowedAtMs(0L)
                statusRef.updateChildren(
                    mapOf(
                        "removalStartedAt" to null,
                        "removalHeartbeatAt" to null,
                        "removalConfirmedAt" to null
                    )
                )
            }
        }, REMOVAL_MARK_MS + 1_000L)
    }

    fun observeParentStatus(parentId: String): Flow<ChildPresence> =
        if (parentId.isBlank()) callbackFlow { trySend(ChildPresence()); awaitClose {} }
        else observeChildPresence(parentStatusKey(parentId))

    private fun clearRemovalMarkLater(statusRef: DatabaseReference) {
        mainHandler.postDelayed({
            // Still installed: it was not uninstalled after all.
            if (!removalRunning()) {
                stopRemovalHeartbeat()
                preferences.setRemovalAllowedAtMs(0L)
                statusRef.updateChildren(
                    mapOf(
                        "removalStartedAt" to null,
                        "removalHeartbeatAt" to null,
                        "removalConfirmedAt" to null
                    )
                )
            }
        }, REMOVAL_MARK_MS + 1_000L)
    }

    fun removeStatus(childDeviceId: String) {
        if (childDeviceId.isNotBlank()) rootRef()?.child("status")?.child(childDeviceId)?.removeValue()
    }

    /** Kept on the phone: turning the device admin off, which comes before the uninstall, restarts the app. */
    private fun removalRunning() =
        System.currentTimeMillis() - preferences.getRemovalAllowedAtMs() in 0 until REMOVAL_MARK_MS

    private fun rootRef(): DatabaseReference? {
        return runCatching { FirebaseDatabase.getInstance().reference }.getOrNull()
    }

    fun startChildPresence(
        childDeviceId: String,
        batteryLevel: Int,
        isCharging: Boolean,
        activeAppPackage: String,
        activeAppName: String
    ) {
        if (childDeviceId.isBlank()) return
        val db = rootRef() ?: return

        synchronized(lock) {
            pausedOfflineChildId = null
            if (batteryLevel in 0..100) {
                latestBatteryLevel = batteryLevel
                latestCharging = isCharging
            }
            if (activeAppPackage.isNotBlank()) {
                latestAppPackage = activeAppPackage
                latestAppName = activeAppName.ifBlank { "Active" }
            }

            if (activeChildId == childDeviceId && connectedListener != null) {
                publishLiveTelemetryLocked(
                    db = db,
                    childDeviceId = childDeviceId,
                    batteryLevel = latestBatteryLevel,
                    isCharging = latestCharging,
                    activeAppPackage = latestAppPackage,
                    activeAppName = latestAppName
                )
                return
            }

            stopChildPresenceLocked(db)
            activeChildId = childDeviceId

            val connectedRef = db.child(".info").child("connected")
            val statusRef = db.child("status").child(childDeviceId)

            val listener = object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val connected = snapshot.getValue(Boolean::class.java) ?: false
                    if (!connected) return
                    if (activeChildId != childDeviceId) return

                    val offlinePayload = mapOf(
                        "online" to false,
                        "lastSeen" to ServerValue.TIMESTAMP
                    )
                    statusRef.onDisconnect().updateChildren(offlinePayload)

                    if (removalRunning()) {
                        startRemovalHeartbeat(childDeviceId, statusRef)
                        clearRemovalMarkLater(statusRef)
                    } else {
                        stopRemovalHeartbeat()
                        statusRef.updateChildren(
                            mapOf(
                                "removalStartedAt" to null,
                                "removalHeartbeatAt" to null,
                                "removalConfirmedAt" to null
                            )
                        )
                    }
                    val onlinePayload = mapOf(
                        "online" to true,
                        "lastSeen" to ServerValue.TIMESTAMP,
                        "batteryLevel" to latestBatteryLevel,
                        "isCharging" to latestCharging,
                        "activeAppPackage" to latestAppPackage,
                        "activeAppName" to latestAppName
                    )
                    statusRef.updateChildren(onlinePayload)
                }

                override fun onCancelled(error: DatabaseError) = Unit
            }
            connectedListener = listener
            connectedRef.addValueEventListener(listener)
        }
    }

    fun updateChildLiveTelemetry(
        childDeviceId: String,
        batteryLevel: Int,
        isCharging: Boolean,
        activeAppPackage: String,
        activeAppName: String
    ) {
        if (childDeviceId.isBlank()) return
        val db = rootRef() ?: return
        synchronized(lock) {
            if (pausedOfflineChildId == childDeviceId) return
            if (activeChildId != childDeviceId) {
                startChildPresence(
                    childDeviceId = childDeviceId,
                    batteryLevel = batteryLevel,
                    isCharging = isCharging,
                    activeAppPackage = activeAppPackage,
                    activeAppName = activeAppName
                )
                return
            }
            publishLiveTelemetryLocked(
                db = db,
                childDeviceId = childDeviceId,
                batteryLevel = batteryLevel,
                isCharging = isCharging,
                activeAppPackage = activeAppPackage,
                activeAppName = activeAppName
            )
        }
    }

    private fun publishLiveTelemetryLocked(
        db: DatabaseReference,
        childDeviceId: String,
        batteryLevel: Int,
        isCharging: Boolean,
        activeAppPackage: String,
        activeAppName: String
    ) {
        if (batteryLevel in 0..100) {
            latestBatteryLevel = batteryLevel
            latestCharging = isCharging
        }
        if (activeAppPackage.isNotBlank() || activeAppName.isNotBlank()) {
            latestAppPackage = activeAppPackage
            latestAppName = activeAppName.ifBlank { "Active" }
        }

        val statusRef = db.child("status").child(childDeviceId)
        val payload = mapOf(
            "online" to true,
            "lastSeen" to ServerValue.TIMESTAMP,
            "batteryLevel" to latestBatteryLevel,
            "isCharging" to latestCharging,
            "activeAppPackage" to latestAppPackage,
            "activeAppName" to latestAppName
        )
        statusRef.updateChildren(payload)
    }

    fun setProtectionPausedOffline(childDeviceId: String) {
        if (childDeviceId.isBlank()) return
        val db = rootRef()
        synchronized(lock) {
            val alreadyPaused = pausedOfflineChildId == childDeviceId &&
                connectedListener == null &&
                activeChildId == null &&
                latestBatteryLevel == -1
            latestBatteryLevel = -1
            latestCharging = false
            latestAppPackage = ""
            latestAppName = "Protection Paused"
            stopChildPresenceLocked(db)
            pausedOfflineChildId = childDeviceId
            if (db != null && !alreadyPaused) {
                val statusRef = db.child("status").child(childDeviceId)
                runCatching { statusRef.onDisconnect().cancel() }
                statusRef.updateChildren(
                    mapOf(
                        "online" to false,
                        "batteryLevel" to -1,
                        "isCharging" to false,
                        "activeAppPackage" to "",
                        "activeAppName" to "Protection Paused",
                        "lastSeen" to ServerValue.TIMESTAMP
                    )
                )
            }
        }
    }

    fun setExplicitOffline(childDeviceId: String) {
        if (childDeviceId.isBlank()) return
        val db = rootRef() ?: return
        synchronized(lock) {
            pausedOfflineChildId = null
            latestBatteryLevel = -1
            latestCharging = false
            latestAppPackage = ""
            latestAppName = "Offline"
            stopChildPresenceLocked(db)
            val statusRef = db.child("status").child(childDeviceId)
            runCatching { statusRef.onDisconnect().cancel() }
            statusRef.updateChildren(
                mapOf(
                    "online" to false,
                    "batteryLevel" to -1,
                    "isCharging" to false,
                    "activeAppPackage" to "",
                    "activeAppName" to "Offline",
                    "lastSeen" to ServerValue.TIMESTAMP
                )
            )
        }
    }

    fun stopChildPresence() {
        val db = rootRef()
        synchronized(lock) {
            stopChildPresenceLocked(db)
        }
    }

    private fun stopChildPresenceLocked(db: DatabaseReference?) {
        stopRemovalHeartbeat()
        val prevId = activeChildId
        val listener = connectedListener
        if (db != null) {
            if (listener != null) {
                db.child(".info").child("connected").removeEventListener(listener)
            }
            if (!prevId.isNullOrBlank()) {
                runCatching { db.child("status").child(prevId).onDisconnect().cancel() }
            }
        }
        connectedListener = null
        activeChildId = null
    }

    fun observeChildPresence(childDeviceId: String): Flow<ChildPresence> = callbackFlow {
        trySend(ChildPresence())
        val db = rootRef()
        if (db == null || childDeviceId.isBlank()) {
            awaitClose {}
            return@callbackFlow
        }
        ensureServerOffsetListener(db)

        val statusRef = db.child("status").child(childDeviceId)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val presence = runCatching {
                    val online = snapshot.child("online").value as? Boolean ?: false
                    val lastSeen = (snapshot.child("lastSeen").value as? Number)?.toLong() ?: 0L
                    val battery = (snapshot.child("batteryLevel").value as? Number)?.toInt() ?: -1
                    val charging = snapshot.child("isCharging").value as? Boolean ?: false
                    val activePkg = snapshot.child("activeAppPackage").value?.toString().orEmpty()
                    val activeName = snapshot.child("activeAppName").value?.toString()?.takeIf { it.isNotBlank() } ?: "Idle"
                    ChildPresence(
                        online = online,
                        lastSeen = lastSeen,
                        batteryLevel = battery,
                        isCharging = charging,
                        activeAppPackage = activePkg,
                        activeAppName = activeName,
                        removalStartedAt = (snapshot.child("removalStartedAt").value as? Number)?.toLong() ?: 0L,
                        removalConfirmedAt = (snapshot.child("removalConfirmedAt").value as? Number)?.toLong() ?: 0L,
                        removalHeartbeatAt = (snapshot.child("removalHeartbeatAt").value as? Number)?.toLong() ?: 0L
                    )
                }.getOrDefault(ChildPresence())
                trySend(presence)
            }

            override fun onCancelled(error: DatabaseError) {
                trySend(ChildPresence())
            }
        }
        statusRef.addValueEventListener(listener)
        awaitClose { statusRef.removeEventListener(listener) }
    }

    private companion object {
        const val REMOVAL_MARK_MS = 3 * 60_000L
    }
}
