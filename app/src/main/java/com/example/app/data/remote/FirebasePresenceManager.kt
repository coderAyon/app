package com.example.app.data.remote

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

class FirebasePresenceManager {

    private var activeChildId: String? = null
    private var connectedListener: ValueEventListener? = null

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

        if (activeChildId == childDeviceId && connectedListener != null) {
            updateChildLiveTelemetry(
                childDeviceId = childDeviceId,
                batteryLevel = batteryLevel,
                isCharging = isCharging,
                activeAppPackage = activeAppPackage,
                activeAppName = activeAppName
            )
            return
        }

        stopChildPresence()
        activeChildId = childDeviceId

        val connectedRef = db.child(".info").child("connected")
        val statusRef = db.child("status").child(childDeviceId)

        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val connected = snapshot.getValue(Boolean::class.java) ?: false
                if (!connected) return

                val offlinePayload = mapOf(
                    "online" to false,
                    "lastSeen" to ServerValue.TIMESTAMP
                )
                statusRef.onDisconnect().updateChildren(offlinePayload)

                val onlinePayload = mapOf(
                    "online" to true,
                    "lastSeen" to ServerValue.TIMESTAMP,
                    "batteryLevel" to batteryLevel,
                    "isCharging" to isCharging,
                    "activeAppPackage" to activeAppPackage,
                    "activeAppName" to activeAppName
                )
                statusRef.updateChildren(onlinePayload)
            }

            override fun onCancelled(error: DatabaseError) = Unit
        }
        connectedListener = listener
        connectedRef.addValueEventListener(listener)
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
        val statusRef = db.child("status").child(childDeviceId)
        val payload = mapOf(
            "online" to true,
            "lastSeen" to ServerValue.TIMESTAMP,
            "batteryLevel" to batteryLevel,
            "isCharging" to isCharging,
            "activeAppPackage" to activeAppPackage,
            "activeAppName" to activeAppName
        )
        statusRef.updateChildren(payload)
    }

    fun setExplicitOffline(childDeviceId: String) {
        if (childDeviceId.isBlank()) return
        val db = rootRef() ?: return
        db.child("status").child(childDeviceId).updateChildren(
            mapOf(
                "online" to false,
                "lastSeen" to ServerValue.TIMESTAMP
            )
        )
    }

    fun stopChildPresence() {
        val db = rootRef()
        val listener = connectedListener
        if (db != null && listener != null) {
            db.child(".info").child("connected").removeEventListener(listener)
        }
        connectedListener = null
        activeChildId = null
    }

    fun observeChildPresence(childDeviceId: String): Flow<ChildPresence> = callbackFlow {
        val db = rootRef()
        if (db == null || childDeviceId.isBlank()) {
            trySend(ChildPresence())
            awaitClose {}
            return@callbackFlow
        }

        val statusRef = db.child("status").child(childDeviceId)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val online = snapshot.child("online").getValue(Boolean::class.java) ?: false
                val lastSeen = snapshot.child("lastSeen").getValue(Long::class.java) ?: 0L
                val battery = snapshot.child("batteryLevel").getValue(Int::class.java) ?: -1
                val charging = snapshot.child("isCharging").getValue(Boolean::class.java) ?: false
                val activePkg = snapshot.child("activeAppPackage").getValue(String::class.java) ?: ""
                val activeName = snapshot.child("activeAppName").getValue(String::class.java) ?: "Idle"
                trySend(
                    ChildPresence(
                        online = online,
                        lastSeen = lastSeen,
                        batteryLevel = battery,
                        isCharging = charging,
                        activeAppPackage = activePkg,
                        activeAppName = activeName
                    )
                )
            }

            override fun onCancelled(error: DatabaseError) {
                trySend(ChildPresence())
            }
        }
        statusRef.addValueEventListener(listener)
        awaitClose { statusRef.removeEventListener(listener) }
    }
}
