package com.example.fixeditair.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.ui.graphics.vector.ImageVector

sealed interface AppRoute {
    val routeId: String
    val title: String
    val icon: ImageVector

    data object Dashboard : AppRoute {
        override val routeId: String = "dashboard"
        override val title: String = "Dashboard"
        override val icon: ImageVector = Icons.Rounded.Dashboard
    }

    data object AlertPatterns : AppRoute {
        override val routeId: String = "alert_patterns"
        override val title: String = "Alerts"
        override val icon: ImageVector = Icons.Rounded.NotificationsActive
    }

    data object Alarms : AppRoute {
        override val routeId: String = "alarms"
        override val title: String = "Alarms"
        override val icon: ImageVector = Icons.Rounded.Alarm
    }

    data object QuietHours : AppRoute {
        override val routeId: String = "quiet_hours"
        override val title: String = "Quiet"
        override val icon: ImageVector = Icons.Rounded.Bedtime
    }

    companion object {
        val entries: List<AppRoute> = listOf(Dashboard, AlertPatterns, Alarms, QuietHours)

        fun fromRouteId(routeId: String): AppRoute = when (routeId) {
            AlertPatterns.routeId -> AlertPatterns
            Alarms.routeId -> Alarms
            QuietHours.routeId -> QuietHours
            else -> Dashboard
        }
    }
}
