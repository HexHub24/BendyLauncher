package com.hex.bendylauncher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class Wallpaper(val id: String, val name: String, val res: Int)

class BgTheme(val id: String, val name: String, val top: Color, val bottom: Color)

object Backgrounds {

    val themes = listOf(
        BgTheme("midnight", "Midnight", Color(0xFF0B1026), Color(0xFF241552)),
        BgTheme("ocean", "Ocean", Color(0xFF06202F), Color(0xFF0F5C73)),
        BgTheme("sunset", "Sunset", Color(0xFF2A1245), Color(0xFFB5483C)),
        BgTheme("forest", "Forest", Color(0xFF07201A), Color(0xFF1F5D3C)),
        BgTheme("berry", "Berry", Color(0xFF2B0A2E), Color(0xFF7A1F5C)),
        BgTheme("dusk", "Dusk", Color(0xFF1A1B3A), Color(0xFF3E5C8A)),
        BgTheme("ember", "Ember", Color(0xFF2D1B12), Color(0xFF8A4B2A)),
        BgTheme("charcoal", "Charcoal", Color(0xFF111827), Color(0xFF374151)),
    )

    val wallpapers = listOf(
        Wallpaper("aurora", "Aurora", R.drawable.wp_aurora),
        Wallpaper("dusk", "Twilight", R.drawable.wp_dusk),
        Wallpaper("night", "Starry night", R.drawable.wp_night),
        Wallpaper("ocean", "Deep ocean", R.drawable.wp_ocean),
        Wallpaper("glow", "Glow", R.drawable.wp_glow),
        Wallpaper("mist", "Misty hills", R.drawable.wp_mist),
    )

    fun wallpaper(id: String): Wallpaper? = wallpapers.firstOrNull { it.id == id }

    fun theme(id: String): BgTheme = themes.firstOrNull { it.id == id } ?: themes.first()

    fun fileFor(context: Context, profile: String): File =
        File(context.filesDir, "bg_${profile.hashCode()}.jpg")

    /** Blocking: call from a background thread. Saves a downscaled copy; returns false on any failure. */
    fun download(context: Context, url: String, profile: String): Boolean {
        try {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 20_000
            conn.instanceFollowRedirects = true
            val bytes: ByteArray
            try {
                if (conn.responseCode !in 200..299) return false
                val out = ByteArrayOutputStream()
                conn.inputStream.use { input ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        if (out.size() > 25 * 1024 * 1024) return false
                    }
                }
                bytes = out.toByteArray()
            } finally {
                conn.disconnect()
            }

            val bounds = BitmapFactory.Options()
            bounds.inJustDecodeBounds = true
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0) return false

            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 1920) sample *= 2
            val options = BitmapFactory.Options()
            options.inSampleSize = sample
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return false

            fileFor(context, profile).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            return true
        } catch (e: Exception) {
            return false
        }
    }

    fun load(context: Context, profile: String): ImageBitmap? {
        val file = fileFor(context, profile)
        if (!file.exists()) return null
        return BitmapFactory.decodeFile(file.path)?.asImageBitmap()
    }
}
