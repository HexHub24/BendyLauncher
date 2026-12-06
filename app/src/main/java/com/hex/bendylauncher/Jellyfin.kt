package com.hex.bendylauncher

import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** One poster / card on the home screen. */
class JfItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val landscapeUrl: String,
    val posterUrl: String,
    val positionTicks: Long,
    val progress: Float,
)

class JfLogin(val token: String, val userId: String, val name: String)

/** Minimal Jellyfin client. All functions block: call them from a background thread. */
object Jellyfin {

    const val APP_PACKAGE = "org.jellyfin.androidtv"

    private class Reply(val code: Int, val body: String)

    private fun auth(deviceId: String, token: String): String {
        val base = "MediaBrowser Client=\"BendyLauncher\", Device=\"${Build.MODEL}\", " +
            "DeviceId=\"$deviceId\", Version=\"1.0\""
        return if (token.isEmpty()) base else "$base, Token=\"$token\""
    }

    private fun call(
        method: String,
        url: String,
        deviceId: String,
        token: String,
        body: String? = null,
    ): Reply? {
        try {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 8_000
            conn.readTimeout = 15_000
            conn.requestMethod = method
            conn.setRequestProperty("Authorization", auth(deviceId, token))
            conn.setRequestProperty("Accept", "application/json")
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toByteArray()) }
            }
            try {
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
                return Reply(code, text)
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            return null
        }
    }

    /** Turns what the person typed into a clean base address, or "" if it's empty. */
    fun normalize(raw: String): String {
        var s = raw.trim().trimEnd('/')
        if (s.isEmpty()) return ""
        if (!s.startsWith("http://") && !s.startsWith("https://")) s = "http://$s"
        return s
    }

    /** True if a Jellyfin server answers at this address. */
    fun ping(server: String, deviceId: String): Boolean {
        val r = call("GET", "$server/System/Info/Public", deviceId, "") ?: return false
        return r.code == 200 && r.body.contains("ServerName")
    }

    fun quickConnectEnabled(server: String, deviceId: String): Boolean {
        val r = call("GET", "$server/QuickConnect/Enabled", deviceId, "") ?: return false
        return r.code == 200 && r.body.trim().equals("true", ignoreCase = true)
    }

    class QuickConnect(val code: String, val secret: String)

    fun quickConnectStart(server: String, deviceId: String): QuickConnect? {
        val r = call("POST", "$server/QuickConnect/Initiate", deviceId, "") ?: return null
        if (r.code != 200) return null
        return try {
            val j = JSONObject(r.body)
            QuickConnect(j.getString("Code"), j.getString("Secret"))
        } catch (e: Exception) {
            null
        }
    }

    fun quickConnectApproved(server: String, deviceId: String, secret: String): Boolean {
        val r = call("GET", "$server/QuickConnect/Connect?secret=${enc(secret)}", deviceId, "") ?: return false
        if (r.code != 200) return false
        return try {
            JSONObject(r.body).optBoolean("Authenticated", false)
        } catch (e: Exception) {
            false
        }
    }

    fun loginWithQuickConnect(server: String, deviceId: String, secret: String): JfLogin? {
        val body = JSONObject().put("Secret", secret).toString()
        return parseLogin(call("POST", "$server/Users/AuthenticateWithQuickConnect", deviceId, "", body))
    }

    fun loginWithPassword(server: String, deviceId: String, user: String, password: String): JfLogin? {
        val body = JSONObject().put("Username", user).put("Pw", password).toString()
        return parseLogin(call("POST", "$server/Users/AuthenticateByName", deviceId, "", body))
    }

    private fun parseLogin(r: Reply?): JfLogin? {
        if (r == null || r.code != 200) return null
        return try {
            val j = JSONObject(r.body)
            val user = j.getJSONObject("User")
            JfLogin(j.getString("AccessToken"), user.getString("Id"), user.optString("Name"))
        } catch (e: Exception) {
            null
        }
    }

    /** Result of a content fetch: null means "couldn't reach the server / not signed in". */
    class Rows(val continueWatching: List<JfItem>, val latest: List<JfItem>)

    fun fetchRows(server: String, deviceId: String, token: String, userId: String): Rows? {
        val resume = call(
            "GET",
            "$server/Users/$userId/Items/Resume?Limit=12&Recursive=true&MediaTypes=Video" +
                "&Fields=PrimaryImageAspectRatio&ImageTypeLimit=1&EnableImageTypes=Primary,Backdrop",
            deviceId, token,
        )
        // 401 means the saved login is no longer valid.
        if (resume == null || resume.code != 200) return null
        val next = call(
            "GET",
            "$server/Shows/NextUp?UserId=$userId&Limit=12&Fields=PrimaryImageAspectRatio" +
                "&ImageTypeLimit=1&EnableImageTypes=Primary,Backdrop",
            deviceId, token,
        )
        val latest = call(
            "GET",
            "$server/Users/$userId/Items/Latest?Limit=16&Fields=PrimaryImageAspectRatio" +
                "&ImageTypeLimit=1&EnableImageTypes=Primary",
            deviceId, token,
        )

        val continueItems = ArrayList<JfItem>()
        val seen = HashSet<String>()
        for (j in itemsOf(resume.body, wrapped = true) + itemsOf(next?.body, wrapped = true)) {
            val item = toItem(server, token, j) ?: continue
            if (seen.add(item.id)) continueItems += item
        }
        val latestItems = itemsOf(latest?.body, wrapped = false).mapNotNull { toItem(server, token, it) }
        return Rows(continueItems.take(12), latestItems)
    }

    private fun itemsOf(body: String?, wrapped: Boolean): List<JSONObject> {
        if (body.isNullOrEmpty()) return emptyList()
        return try {
            val arr: JSONArray = if (wrapped) JSONObject(body).getJSONArray("Items") else JSONArray(body)
            (0 until arr.length()).map { arr.getJSONObject(it) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun toItem(server: String, token: String, j: JSONObject): JfItem? {
        val id = j.optString("Id")
        if (id.isEmpty()) return null
        val type = j.optString("Type")
        val name = j.optString("Name")
        val series = j.optString("SeriesName")
        val year = j.optInt("ProductionYear", 0)

        val title = if (type == "Episode" && series.isNotEmpty()) series else name
        val subtitle = if (type == "Episode") {
            val s = j.optInt("ParentIndexNumber", 0)
            val e = j.optInt("IndexNumber", 0)
            val tag = if (s > 0 && e > 0) "S$s:E$e  " else ""
            tag + name
        } else if (year > 0) {
            year.toString()
        } else {
            ""
        }

        val tags = j.optJSONObject("ImageTags")
        val hasPrimary = tags != null && tags.has("Primary")
        val hasBackdrop = (j.optJSONArray("BackdropImageTags")?.length() ?: 0) > 0
        val seriesId = j.optString("SeriesId")
        val seriesPrimary = j.optString("SeriesPrimaryImageTag")
        val key = "api_key=${enc(token)}"

        val landscape = when {
            type == "Episode" && hasPrimary -> "$server/Items/$id/Images/Primary?maxWidth=480&$key"
            hasBackdrop -> "$server/Items/$id/Images/Backdrop?maxWidth=480&$key"
            hasPrimary -> "$server/Items/$id/Images/Primary?maxWidth=480&$key"
            seriesId.isNotEmpty() && seriesPrimary.isNotEmpty() ->
                "$server/Items/$seriesId/Images/Primary?maxWidth=480&$key"
            else -> ""
        }
        val poster = when {
            hasPrimary -> "$server/Items/$id/Images/Primary?maxHeight=330&$key"
            seriesId.isNotEmpty() && seriesPrimary.isNotEmpty() ->
                "$server/Items/$seriesId/Images/Primary?maxHeight=330&$key"
            else -> ""
        }

        val userData = j.optJSONObject("UserData")
        val ticks = userData?.optLong("PlaybackPositionTicks", 0L) ?: 0L
        val runtime = j.optLong("RunTimeTicks", 0L)
        val progress = if (ticks > 0 && runtime > 0) (ticks.toFloat() / runtime).coerceIn(0f, 1f) else 0f
        return JfItem(id, title, subtitle, landscape, poster, ticks, progress)
    }

    /**
     * Best effort: ask the Jellyfin app on THIS TV (already launched) to play the item, resuming where it left off.
     * Does nothing if no matching session shows up in time.
     */
    fun remotePlay(server: String, deviceId: String, token: String, userId: String, item: JfItem): Boolean {
        val sessionsUrl = "$server/Sessions?ControllableByUserId=$userId"
        repeat(6) {
            val r = call("GET", sessionsUrl, deviceId, token)
            if (r != null && r.code == 200) {
                try {
                    val arr = JSONArray(r.body)
                    val candidates = (0 until arr.length()).map { arr.getJSONObject(it) }.filter {
                        it.optBoolean("SupportsRemoteControl", false) &&
                            it.optString("Client").contains("Android TV", ignoreCase = true)
                    }
                    val mine = candidates.firstOrNull { it.optString("DeviceName").equals(Build.MODEL, ignoreCase = true) }
                        ?: candidates.singleOrNull()
                    if (mine != null) {
                        val url = "$server/Sessions/${mine.getString("Id")}/Playing?playCommand=PlayNow" +
                            "&itemIds=${item.id}&startPositionTicks=${item.positionTicks}"
                        val play = call("POST", url, deviceId, token)
                        return play != null && play.code in 200..299
                    }
                } catch (e: Exception) {
                    // try again below
                }
            }
            Thread.sleep(1500)
        }
        return false
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}
