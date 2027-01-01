package com.hex.bendylauncher

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class Game(
    val id: String,
    val awayAbbr: String,
    val awayLogo: String,
    val awayScore: String,
    val homeAbbr: String,
    val homeLogo: String,
    val homeScore: String,
    val status: String,
    val live: Boolean,
    val started: Boolean,
    val startMs: Long,
)

/** Game scores for a few followed teams, from ESPN's public scoreboard feed (no key). */
object Sports {
    private class Follow(val sport: String, val league: String, val abbr: String)

    private val following = listOf(
        Follow("basketball", "nba", "LAL"),
        Follow("football", "nfl", "SEA"),
        Follow("basketball", "wnba", "IND"),
    )

    private fun get(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 10000
        try {
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    /** What went wrong on the last fetch, for the settings screen ("" = fine). */
    @Volatile var lastError: String = ""

    /** Blocking. Live games first, then what's coming up, then the latest result. */
    fun fetch(): List<Game> {
        lastError = ""
        val zone = ZoneId.systemDefault()
        val fmt = DateTimeFormatter.ofPattern("yyyyMMdd")
        val today = LocalDate.now(zone)
        val now = System.currentTimeMillis()
        val live = mutableListOf<Game>()
        val upcoming = mutableListOf<Game>()
        val finals = mutableListOf<Game>()

        for (f in following) {
            try {
                val base = "https://site.api.espn.com/apis/site/v2/sports/${f.sport}/${f.league}/scoreboard"
                // Ask for one day at a time (the form ESPN reliably supports): yesterday through a week out.
                val events = org.json.JSONArray()
                var failures = 0
                for (offset in -1..7) {
                    val day = today.plusDays(offset.toLong()).format(fmt)
                    try {
                        val arr = JSONObject(get("$base?dates=$day")).optJSONArray("events") ?: continue
                        for (k in 0 until arr.length()) events.put(arr.getJSONObject(k))
                    } catch (e: Exception) {
                        failures++
                    }
                }
                if (failures == 9) throw java.io.IOException("no response")
                for (i in 0 until events.length()) {
                  try {
                    val e = events.getJSONObject(i)
                    val comp = e.getJSONArray("competitions").getJSONObject(0)
                    val teams = comp.getJSONArray("competitors")
                    var home: JSONObject? = null
                    var away: JSONObject? = null
                    for (j in 0 until teams.length()) {
                        val t = teams.getJSONObject(j)
                        if (t.optString("homeAway") == "home") home = t else away = t
                    }
                    if (home == null || away == null) continue
                    val ha = home.getJSONObject("team").optString("abbreviation")
                    val aa = away.getJSONObject("team").optString("abbreviation")
                    if (ha != f.abbr && aa != f.abbr) continue

                    val type = e.getJSONObject("status").getJSONObject("type")
                    val state = type.optString("state")
                    val startMs = runCatching { Instant.parse(e.getString("date").let { if (it.length == 17) it.dropLast(1) + ":00Z" else it }).toEpochMilli() }
                        .getOrDefault(0L)
                    val started = state != "pre"
                    val text = when (state) {
                        "pre" -> java.time.Instant.ofEpochMilli(startMs).atZone(zone)
                            .format(DateTimeFormatter.ofPattern("EEE h:mm a", Locale.US))
                        else -> type.optString("shortDetail")
                    }
                    val game = Game(
                        id = e.getString("id"),
                        awayAbbr = aa,
                        awayLogo = away.getJSONObject("team").optString("logo"),
                        awayScore = away.optString("score"),
                        homeAbbr = ha,
                        homeLogo = home.getJSONObject("team").optString("logo"),
                        homeScore = home.optString("score"),
                        status = text,
                        live = state == "in",
                        started = started,
                        startMs = startMs,
                    )
                    when (state) {
                        "in" -> live += game
                        "pre" -> if (startMs > now - 3 * 3600_000L) upcoming += game
                        else -> if (now - startMs < 36 * 3600_000L) finals += game
                    }
                  } catch (e: Exception) {
                    lastError = "Bad game data: ${e.message}"
                  }
                }
            } catch (e: Exception) {
                // One league failing shouldn't hide the others.
                lastError = "${f.league.uppercase()}: ${e.javaClass.simpleName} ${e.message ?: ""}".take(60)
            }
        }
        val next = upcoming.sortedBy { it.startMs }.take(3)
        val last = finals.sortedByDescending { it.startMs }.take(2)
        return (live + next + last).distinctBy { it.id }.take(7)
    }
}
