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

    /**
     * Android removes an app without telling it. So the moment the uninstall is allowed is noted here;
     * when the phone goes offline right after it, the parent takes the device off its list.
     */
    fun markRemovalStarted(childDeviceId: String) {
        if (childDeviceId.isBlank()) return
        val statusRef = rootRef()?.child("status")?.child(childDeviceId) ?: return
        preferences.setRemovalAllowedAtMs(System.currentTimeMillis())
        statusRef.updateChildren(mapOf("removalStartedAt" to ServerValue.TIMESTAMP))
        clearRemovalMarkLater(statusRef)
    }

    private fun clearRemovalMarkLater(statusRef: DatabaseReference) {
        Handler(Looper.getMainLooper()).postDelayed({
            // Still installed: it was not uninstalled after all.
            if (!removalRunning()) {
                preferences.setRemovalAllowedAtMs(0L)
                statusRef.child("removalStartedAt").removeValue()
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
                        clearRemovalMarkLater(statusRef)
                    } else {
                        statusRef.child("removalStartedAt").removeValue()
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
                        removalStartedAt = (snapshot.child("removalStartedAt").value as? Number)?.toLong() ?: 0L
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
