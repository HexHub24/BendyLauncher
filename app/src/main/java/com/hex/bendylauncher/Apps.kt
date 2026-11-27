package com.hex.bendylauncher

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

/** One launchable app. [banner] is the wide TV banner (Netflix, Plex, ...) when the app provides one. */
data class AppEntry(
    val pkg: String,
    val label: String,
    val icon: ImageBitmap,
    val banner: ImageBitmap?,
)

object Apps {

    /** Everything on the device that has a TV (or normal) launcher entry, except this launcher itself. */
    fun load(context: Context): List<AppEntry> {
        val pm = context.packageManager
        val seen = HashSet<String>()
        val result = ArrayList<AppEntry>()
        for (category in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            val query = Intent(Intent.ACTION_MAIN).addCategory(category)
            for (info in pm.queryIntentActivities(query, 0)) {
                val pkg = info.activityInfo.packageName
                if (pkg == context.packageName || !seen.add(pkg)) continue
                val label = info.loadLabel(pm).toString()
                val icon = info.loadIcon(pm).toBitmap(192, 192).asImageBitmap()
                val banner = info.activityInfo.loadBanner(pm)?.toBitmap(480, 270)?.asImageBitmap()
                result += AppEntry(pkg, label, icon, banner)
            }
        }
        return result.sortedBy { it.label.lowercase() }
    }

    /** System clutter we hide by default (still reachable through Edit mode). */
    fun isDefaultHidden(pkg: String): Boolean =
        pkg.startsWith("com.android.") ||
            pkg.startsWith("com.google.android.apps.tv.") ||
            pkg.startsWith("com.google.android.tv") ||
            pkg == "com.google.android.tvlauncher"

    fun launch(context: Context, pkg: String) {
        val pm = context.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(pkg)
            ?: pm.getLaunchIntentForPackage(pkg)
            ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun openSettings(context: Context) {
        context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
