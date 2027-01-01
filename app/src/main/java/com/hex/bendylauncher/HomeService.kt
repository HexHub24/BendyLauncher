package com.hex.bendylauncher

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Google TV won't let a normal app be the home screen, so when the stock home screen
 * opens, this service brings BendyLauncher to the front instead.
 * It only listens for window changes of the stock launcher and reads no screen content.
 */
class HomeService : AccessibilityService() {

    private var lastLaunch = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg !in STOCK_LAUNCHERS) return
        // Only real screens (activities), not small overlays that happen to belong to the same app.
        val cls = event.className?.toString() ?: return
        if (!cls.contains("Activity")) return

        val now = System.currentTimeMillis()
        if (now - lastLaunch < 800) return
        lastLaunch = now

        val intent = Intent(this, MainActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        )
        try {
            startActivity(intent)
        } catch (e: Exception) {
            // Nothing sensible to do; the next Home press tries again.
        }
    }

    override fun onInterrupt() = Unit

    companion object {
        private val STOCK_LAUNCHERS = setOf(
            "com.google.android.apps.tv.launcherx",
            "com.google.android.tvlauncher",
        )

        /** True when the person has switched this service on in Accessibility settings. */
        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            val me = ComponentName(context, HomeService::class.java).flattenToString()
            return enabled.split(':').any { it.equals(me, ignoreCase = true) }
        }

        /**
         * Switches the service on by itself, if the one-time permission has been granted with:
         * pm grant com.hex.bendylauncher android.permission.WRITE_SECURE_SETTINGS
         * Does nothing otherwise.
         */
        fun ensureEnabled(context: Context) {
            if (isEnabled(context)) return
            if (context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") !=
                PackageManager.PERMISSION_GRANTED
            ) return
            try {
                val resolver = context.contentResolver
                val me = ComponentName(context, HomeService::class.java).flattenToString()
                val current = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
                val list = current.split(':').filter { it.isNotBlank() }.toMutableList()
                if (list.none { it.equals(me, ignoreCase = true) }) list += me
                Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, list.joinToString(":"))
                Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            } catch (e: Exception) {
                // Not allowed on this device: the manual steps still work.
            }
        }

        fun openSettings(context: Context) {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
