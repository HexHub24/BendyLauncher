package com.hex.bendylauncher

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.pm.PackageInstaller
import android.os.Build
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

/** Checks the rolling "latest" GitHub release and installs a newer APK. */
object Updater {
    private const val API = "https://api.github.com/repos/HexHub24/BendyLauncher/releases/tags/latest"
    private const val ASSET = "bendy-launcher.apk"

    class Release(val downloadUrl: String, val publishedAt: Long)

    /** Blocking. Returns the newest release, or null if it can't be reached. */
    fun fetchLatest(): Release? {
        try {
            val conn = URL(API).openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            try {
                if (conn.responseCode !in 200..299) return null
                val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val assets = json.getJSONArray("assets")
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.getString("name") == ASSET) {
                        val time = Instant.parse(a.getString("updated_at")).toEpochMilli()
                        return Release(a.getString("browser_download_url"), time)
                    }
                }
                return null
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            return null
        }
    }

    /** This build was installed after the release was published => nothing newer exists. */
    fun isNewer(context: Context, release: Release): Boolean {
        val installed = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        return release.publishedAt > installed
    }

    /** Blocking. Downloads the APK into the cache; returns the file or null on failure. */
    fun download(context: Context, release: Release): File? {
        try {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            val file = File(dir, ASSET)
            val conn = URL(release.downloadUrl).openConnection() as HttpURLConnection
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.instanceFollowRedirects = true
            try {
                if (conn.responseCode !in 200..299) return null
                conn.inputStream.use { input -> file.outputStream().use { input.copyTo(it) } }
            } finally {
                conn.disconnect()
            }
            return if (file.length() > 100_000) file else null
        } catch (e: Exception) {
            return null
        }
    }

    /** Opens the system installer. If installs aren't allowed yet, opens that permission screen instead. */
    fun install(context: Context, file: File): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return false
        }
        return try {
            sessionInstall(context, file)
            true
        } catch (e: Exception) {
            // Fall back to the plain system installer.
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }
    }

    /**
     * Installs through a PackageInstaller session, like an app store does. Android doesn't
     * apply the "restricted settings" lock (which blocks accessibility) to apps installed this
     * way, so the Home button keeps working after updates.
     */
    private fun sessionInstall(context: Context, file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        if (Build.VERSION.SDK_INT >= 33) params.setPackageSource(PackageInstaller.PACKAGE_SOURCE_STORE)
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            file.inputStream().use { input ->
                session.openWrite("bendy", 0, file.length()).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            val intent = Intent(context, InstallResultReceiver::class.java).setPackage(context.packageName)
            val pending = PendingIntent.getBroadcast(
                context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            session.commit(pending.intentSender)
        }
    }
}

/** Receives the installer's result; shows the confirmation screen when Android asks for it. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1) == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (confirm != null) context.startActivity(confirm)
        }
    }
}
