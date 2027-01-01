package com.hex.bendylauncher

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Tiny SharedPreferences-backed store for profiles and per-profile layout.
 * Lists are stored newline-joined (package and profile names never contain newlines).
 */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("launcher", Context.MODE_PRIVATE)

    private fun getList(key: String): List<String> =
        prefs.getString(key, null)?.split("\n")?.filter { it.isNotEmpty() } ?: emptyList()

    private fun putList(key: String, value: List<String>) {
        prefs.edit().putString(key, value.joinToString("\n")).apply()
    }

    var profiles: List<String>
        get() = getList("profiles").ifEmpty { listOf("Home") }
        set(value) {
            putList("profiles", value)
        }

    var active: String
        get() = prefs.getString("active", null)?.takeIf { it in profiles } ?: profiles.first()
        set(value) {
            prefs.edit().putString("active", value).apply()
        }

    /** Weather city typed by the user; empty means "work it out automatically". */
    var weatherCity: String
        get() = prefs.getString("weather_city", null) ?: ""
        set(value) {
            prefs.edit().putString("weather_city", value).apply()
        }

    /** Per-profile background: "wp:<id>", "theme:<id>" or "url:<link>" (image is cached on disk). */
    fun background(profile: String): String = prefs.getString("bg_$profile", null) ?: "wp:aurora"
    fun setBackground(profile: String, value: String) {
        prefs.edit().putString("bg_$profile", value).apply()
    }

    /** Jellyfin server address (shared by all profiles). */
    var jfServer: String
        get() = prefs.getString("jf_server", null) ?: ""
        set(value) {
            prefs.edit().putString("jf_server", value).apply()
        }

    /** Which kind of TV this box is plugged into: "roku" or "fire". */
    var tvType: String
        get() = prefs.getString("tv_type", null) ?: "roku"
        set(value) {
            prefs.edit().putString("tv_type", value).apply()
        }

    /** Show the sports scores row. */
    var sportsOn: Boolean
        get() = prefs.getBoolean("sports_on", true)
        set(value) {
            prefs.edit().putBoolean("sports_on", value).apply()
        }

    /** Network address of the TV (for switching inputs). */
    var tvHost: String
        get() = prefs.getString("tv_host", null) ?: ""
        set(value) {
            prefs.edit().putString("tv_host", value).apply()
        }

    /** Stable id this launcher presents to Jellyfin. */
    val deviceId: String
        get() = prefs.getString("device_id", null) ?: java.util.UUID.randomUUID().toString().also {
            prefs.edit().putString("device_id", it).apply()
        }

    /** Per-profile Jellyfin login: token, user id, user name (empty when signed out). */
    fun jfToken(profile: String): String = prefs.getString("jf_token_$profile", null) ?: ""
    fun jfUserId(profile: String): String = prefs.getString("jf_uid_$profile", null) ?: ""
    fun jfUserName(profile: String): String = prefs.getString("jf_name_$profile", null) ?: ""
    fun setJfLogin(profile: String, token: String, userId: String, name: String) {
        prefs.edit()
            .putString("jf_token_$profile", token)
            .putString("jf_uid_$profile", userId)
            .putString("jf_name_$profile", name)
            .apply()
    }
    fun clearJfLogin(profile: String) {
        prefs.edit().remove("jf_token_$profile").remove("jf_uid_$profile").remove("jf_name_$profile").apply()
    }

    fun order(profile: String): List<String> = getList("order_$profile")
    fun setOrder(profile: String, value: List<String>) = putList("order_$profile", value)

    fun shown(profile: String): Set<String> = getList("shown_$profile").toSet()
    fun setShown(profile: String, value: Set<String>) = putList("shown_$profile", value.toList())

    fun hidden(profile: String): Set<String> = getList("hidden_$profile").toSet()
    fun setHidden(profile: String, value: Set<String>) = putList("hidden_$profile", value.toList())

    /** Everything worth copying to another TV. Jellyfin sign-in tokens are deliberately left out. */
    fun exportJson(): String {
        val root = JSONObject()
        root.put("v", 1)
        root.put("profiles", JSONArray(profiles))
        root.put("active", active)
        root.put("weatherCity", weatherCity)
        root.put("jfServer", jfServer)
        val perProfile = JSONObject()
        for (name in profiles) {
            perProfile.put(
                name,
                JSONObject()
                    .put("order", JSONArray(order(name)))
                    .put("shown", JSONArray(shown(name).toList()))
                    .put("hidden", JSONArray(hidden(name).toList()))
                    .put("bg", background(name))
            )
        }
        root.put("p", perProfile)
        return root.toString()
    }

    /** Replaces profiles and layouts with an exported copy. Returns false if the text isn't a valid export. */
    fun importJson(text: String): Boolean {
        try {
            val root = JSONObject(text)
            if (root.optInt("v", 0) != 1) return false
            val names = root.getJSONArray("profiles").let { arr -> (0 until arr.length()).map { arr.getString(it) } }
            if (names.isEmpty()) return false
            val perProfile = root.getJSONObject("p")
            fun strings(arr: JSONArray?): List<String> =
                if (arr == null) emptyList() else (0 until arr.length()).map { arr.getString(it) }

            for (old in profiles) if (old !in names) deleteProfile(old)
            profiles = names
            for (name in names) {
                val p = perProfile.optJSONObject(name) ?: continue
                setOrder(name, strings(p.optJSONArray("order")))
                setShown(name, strings(p.optJSONArray("shown")).toSet())
                setHidden(name, strings(p.optJSONArray("hidden")).toSet())
                setBackground(name, p.optString("bg", "wp:aurora"))
            }
            active = root.optString("active", names.first()).takeIf { it in names } ?: names.first()
            weatherCity = root.optString("weatherCity", "")
            val server = root.optString("jfServer", "")
            if (server.isNotEmpty()) jfServer = server
            return true
        } catch (e: Exception) {
            return false
        }
    }

    fun deleteProfile(profile: String) {
        prefs.edit()
            .remove("order_$profile")
            .remove("shown_$profile")
            .remove("hidden_$profile")
            .remove("bg_$profile")
            .remove("jf_token_$profile")
            .remove("jf_uid_$profile")
            .remove("jf_name_$profile")
            .apply()
    }
}
