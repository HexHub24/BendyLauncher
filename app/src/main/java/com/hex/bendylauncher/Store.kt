package com.hex.bendylauncher

import android.content.Context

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

    fun order(profile: String): List<String> = getList("order_$profile")
    fun setOrder(profile: String, value: List<String>) = putList("order_$profile", value)

    fun shown(profile: String): Set<String> = getList("shown_$profile").toSet()
    fun setShown(profile: String, value: Set<String>) = putList("shown_$profile", value.toList())

    fun hidden(profile: String): Set<String> = getList("hidden_$profile").toSet()
    fun setHidden(profile: String, value: Set<String>) = putList("hidden_$profile", value.toList())

    fun deleteProfile(profile: String) {
        prefs.edit()
            .remove("order_$profile")
            .remove("shown_$profile")
            .remove("hidden_$profile")
            .remove("bg_$profile")
            .apply()
    }
}
