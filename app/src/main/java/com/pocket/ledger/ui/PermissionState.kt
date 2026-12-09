package com.pocket.ledger.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

data class PermissionSnapshot(
    val notificationAccess: Boolean,
    val accessibility: Boolean,
    val postNotifications: Boolean,
) {
    companion object {
        fun of(context: android.content.Context): PermissionSnapshot = PermissionSnapshot(
            notificationAccess = Permissions.isNotificationListenerEnabled(context),
            accessibility = Permissions.isAccessibilityEnabled(context),
            postNotifications = Permissions.canPostNotifications(context),
        )
    }
}

/** 每次回到前台重新读一遍权限状态（用户可能刚去系统设置里开了） */
@Composable
fun rememberPermissionSnapshot(): PermissionSnapshot {
    val context = LocalContext.current
    var snapshot by remember { mutableStateOf(PermissionSnapshot.of(context)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                snapshot = PermissionSnapshot.of(context)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return snapshot
}
