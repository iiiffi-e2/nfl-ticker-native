package com.example.nflticker

import android.content.Context
import android.text.format.DateFormat
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class Team(val code: String, val score: Int, val winner: Boolean)

data class Game(
    val id: String,
    val kickoff: Long,          // ms since 1970
    val state: String,          // "pre" | "in" | "post"
    val statusName: String,     // STATUS_HALFTIME, STATUS_END_PERIOD, ...
    val completed: Boolean,
    val period: Int,
    val clock: String,
    val away: Team,
    val home: Team,
)

/** Gets this week's games, keeps the last good list, and words each game's state. No UI here. */
object Scores {
    private const val ENDPOINT = "https://site.api.espn.com/apis/site/v2/sports/football/nfl/scoreboard"
    private const val PREFS = "scores"
    private const val KEY = "games"

    /** Kickoff times and "today" are always Central Time, whatever zone the phone is set to. */
    val ZONE: ZoneId = ZoneId.of("America/Chicago")
    private const val LOADED = "loaded"

    @Throws(IOException::class)
    fun fetch(): List<Game> {
        val c = URL(ENDPOINT).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        try {
            if (c.responseCode != 200) throw IOException("scores ${c.responseCode}")
            val events = JSONObject(c.inputStream.bufferedReader().use { it.readText() }).optJSONArray("events")
                ?: throw IOException("no events")
            return (0 until minOf(events.length(), 40)).mapNotNull { parse(events.getJSONObject(it)) }
        } finally {
            c.disconnect()
        }
    }

    private fun parse(e: JSONObject): Game? {
        val kickoff = runCatching { OffsetDateTime.parse(e.optString("date")).toInstant().toEpochMilli() }.getOrNull() ?: return null
        val status = e.optJSONObject("status")
        val type = status?.optJSONObject("type")
        val competitors = e.optJSONArray("competitions")?.optJSONObject(0)?.optJSONArray("competitors")
        fun side(which: String): Team {
            for (i in 0 until (competitors?.length() ?: 0)) {
                val x = competitors!!.getJSONObject(i)
                if (x.optString("homeAway") == which) {
                    return Team(x.optJSONObject("team")?.optString("abbreviation", "?")?.take(4) ?: "?", x.optString("score").toIntOrNull() ?: 0, x.optBoolean("winner", false))
                }
            }
            return Team("?", 0, false)
        }
        val state = type?.optString("state").let { if (it == "in" || it == "post") it!! else "pre" }
        return Game(e.optString("id"), kickoff, state, type?.optString("name") ?: "", type?.optBoolean("completed", false) ?: false,
            status?.optInt("period", 0) ?: 0, (status?.optString("displayClock") ?: "").take(5), side("away"), side("home"))
    }

    fun save(context: Context, games: List<Game>) {
        val array = JSONArray()
        for (g in games) {
            array.put(JSONObject().put("id", g.id).put("at", g.kickoff).put("st", g.state).put("name", g.statusName).put("done", g.completed)
                .put("per", g.period).put("clock", g.clock)
                .put("a", JSONObject().put("c", g.away.code).put("p", g.away.score).put("w", g.away.winner))
                .put("h", JSONObject().put("c", g.home.code).put("p", g.home.score).put("w", g.home.winner)))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).putBoolean(LOADED, true).apply()
    }

    /** True once any scores have come in, also an empty week. */
    fun everLoaded(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(LOADED, false)

    fun load(context: Context): List<Game> {
        val text = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(text)
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                fun team(k: String) = o.getJSONObject(k).let { Team(it.getString("c"), it.getInt("p"), it.getBoolean("w")) }
                Game(o.getString("id"), o.getLong("at"), o.getString("st"), o.getString("name"), o.getBoolean("done"), o.getInt("per"), o.getString("clock"), team("a"), team("h"))
            }
        }.getOrDefault(emptyList())
    }

    /** Live games first, then today's kickoffs, then finals. On a day with no game, what comes next leads. */
    fun ordered(games: List<Game>, now: Long = System.currentTimeMillis(), zone: ZoneId = ZONE): List<Game> {
        fun dayOf(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        val today = dayOf(now)
        val anyToday = games.any { dayOf(it.kickoff) == today }
        fun rank(g: Game) = when {
            g.state == "in" -> 0
            g.state == "pre" && dayOf(g.kickoff) == today -> 1
            g.state == "post" -> if (anyToday) 2 else 3
            else -> if (anyToday) 3 else 2
        }
        return games.sortedWith(compareBy<Game> { rank(it) }.thenBy { if (it.state == "post") -it.kickoff else it.kickoff })
    }

    /** "Q3 4:21", "Halftime", "Final OT", "4:25 PM", "Mon 8:15P". */
    fun status(context: Context, g: Game, now: Long = System.currentTimeMillis(), zone: ZoneId = ZONE): String {
        val quarter = if (g.period > 4) "OT" else "Q${g.period}"
        if (g.state == "in") return when {
            g.statusName.contains("HALFTIME") -> "Halftime"
            g.statusName.contains("END_PERIOD") -> "End $quarter"
            else -> "$quarter ${g.clock}"
        }
        if (g.state == "post") return if (!g.completed) "Off" else if (g.period > 4) "Final OT" else "Final"
        // Today: "4:25 PM". Another day: "MON 8:15P", to fit the strip.
        val at = Instant.ofEpochMilli(g.kickoff).atZone(zone)
        val time = at.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm a", Locale.getDefault()))
        if (at.toLocalDate() == Instant.ofEpochMilli(now).atZone(zone).toLocalDate()) return time
        val day = at.format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault()))
        return "$day " + time.replace(Regex("\\s?([AaPp])\\.?[Mm]\\.?$"), "$1")
    }

    /** True while a game is on, or one starts within 15 minutes (or should have started in the last 6 hours). */
    fun busy(games: List<Game>, now: Long = System.currentTimeMillis()): Boolean =
        games.any { it.state == "in" || (it.state == "pre" && it.kickoff - now < 15 * 60_000 && now - it.kickoff < 6 * 3_600_000) }
}
