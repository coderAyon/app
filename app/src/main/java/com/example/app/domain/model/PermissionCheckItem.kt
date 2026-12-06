package com.example.app.domain.model

enum class ChildPermissionType {
    DEVICE_ADMIN,
    ACCESSIBILITY,
    USAGE_ACCESS,
    OVERLAY,
    VPN,
    BATTERY_OPTIMIZATION,
    NOTIFICATIONS
}

data class PermissionCheckItem(
    val type: ChildPermissionType,
    val stepNumber: Int,
    val title: String,
    val subtitle: String,
    val isGranted: Boolean,
    val isMandatory: Boolean = true
)
