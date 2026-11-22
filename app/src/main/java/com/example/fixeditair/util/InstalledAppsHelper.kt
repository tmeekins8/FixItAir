package com.example.fixeditair.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledAppInfo(
    val appName: String,
    val packageName: String
)

object InstalledAppsHelper {
    private const val MAX_CACHED_ICONS = 80
    private val iconCache = LruCache<String, ImageBitmap>(MAX_CACHED_ICONS)

    /**
     * Loads all launchable installed apps on the device (excluding this app),
     * deduplicated by package name and sorted alphabetically by display label.
     */
    suspend fun loadInstalledApps(context: Context): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val ownPackage = context.packageName
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, 0)
        }

        val appsByPackage = LinkedHashMap<String, InstalledAppInfo>(resolveInfos.size)
        for (info in resolveInfos) {
            val packageName = info.activityInfo?.packageName ?: continue
            if (packageName == ownPackage || appsByPackage.containsKey(packageName)) continue
            val label = info.loadLabel(pm).toString().trim().ifEmpty { packageName }
            appsByPackage[packageName] = InstalledAppInfo(
                appName = label,
                packageName = packageName
            )
        }

        appsByPackage.values.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.appName })
    }

    /**
     * Loads and caches the launcher icon for [packageName] off the main thread.
     */
    suspend fun loadAppIcon(
        context: Context,
        packageName: String,
        iconSizePx: Int
    ): ImageBitmap? {
        if (packageName.isBlank() || packageName == "*" || packageName.equals("DEFAULT", ignoreCase = true)) {
            return null
        }

        iconCache.get(packageName)?.let { return it }

        return withContext(Dispatchers.IO) {
            iconCache.get(packageName)?.let { return@withContext it }
            try {
                val drawable = context.packageManager.getApplicationIcon(packageName)
                val bitmap = drawable.toBitmap(
                    width = iconSizePx.coerceAtLeast(1),
                    height = iconSizePx.coerceAtLeast(1)
                ).asImageBitmap()
                iconCache.put(packageName, bitmap)
                bitmap
            } catch (_: Exception) {
                null
            }
        }
    }
}
