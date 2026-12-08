package com.faouzi.tv.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Onglet Fennecs : joueurs algériens, buts, passes décisives et notes après le match.
 * Source gratuite et sans compte : les données publiques d'ESPN (scoreboard + summary).
 * Ici seulement des fonctions pures (testées) ; le suivi en direct est dans [Fennecs].
 */
object FennecsData {

    class Player(val name: String, val keys: Set<String>)

    data class Match(
        val id: String,
        val league: String,
        val leagueName: String,
        val home: String,
        val away: String,
        val homeShort: String,
        val awayShort: String,
        val homeScore: Int?,
        val awayScore: Int?,
        /** "pre" (pas commencé), "in" (en cours), "post" (terminé). */
        val state: String,
        val detail: String,
        val start: Long,
    ) {
        val score: String get() = if (homeScore == null || awayScore == null) "" else "$homeScore - $awayScore"
    }

    /** Un but (ou une passe décisive) d'un joueur algérien. */
    data class Action(val eventId: String, val assist: Boolean, val player: String, val team: String, val minute: String, val penalty: Boolean)

    data class Line(
        val player: String,
        val team: String,
        val home: Boolean,
        val starter: Boolean,
        val played: Boolean,
        val goals: Int,
        val assists: Int,
        val shots: Int,
        val shotsOnTarget: Int,
        val saves: Int,
        val yellow: Int,
        val red: Int,
    )

    class Summary(val actions: List<Action>, val lines: List<Line>)

    /** Minuscules, sans accents ni tirets : « Aït-Nouri » = « ait nouri ». */
    fun norm(s: String): String {
        val d = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        return d.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), " ").trim()
    }

    fun parsePlayers(text: String): List<Player> = text.lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .map { line ->
            val names = line.split("/").map { it.trim() }.filter { it.isNotEmpty() }
            Player(names.first(), names.map(::norm).toSet())
        }

    fun find(name: String, players: List<Player>): Player? {
        val n = norm(name)
        if (n.isEmpty()) return null
        return players.firstOrNull { n in it.keys }
    }

    private val algeria = setOf("algeria", "algerie", "alg", "dza")

    /** Joueur marqué « Algérie » par la source (drapeau / nationalité). */
    fun isAlgerian(athlete: JSONObject?): Boolean {
        if (athlete == null) return false
        val flag = athlete.optJSONObject("flag")?.optString("alt").orEmpty()
        val cit = athlete.optString("citizenship")
        val country = athlete.optJSONObject("citizenshipCountry")?.optString("abbreviation").orEmpty()
        return listOf(flag, cit, country).any { norm(it) in algeria }
    }

    private val isoFormats = listOf("yyyy-MM-dd'T'HH:mm'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")

    fun parseDate(s: String): Long {
        for (f in isoFormats) {
            try {
                val p = SimpleDateFormat(f, Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC"); isLenient = false }
                return p.parse(s)?.time ?: continue
            } catch (_: Exception) { }
        }
        return 0L
    }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun team(o: JSONObject?): Triple<String, String, Int?> {
        val t = o?.optJSONObject("team")
        val name = t?.optString("displayName").orEmpty().ifEmpty { t?.optString("name").orEmpty() }
        val short = t?.optString("shortDisplayName").orEmpty().ifEmpty { name }
        val score = o?.opt("score")?.let { s ->
            when (s) {
                is Number -> s.toInt()
                is JSONObject -> s.optString("displayValue").toIntOrNull() ?: s.optDouble("value", Double.NaN).takeIf { !it.isNaN() }?.toInt()
                else -> s.toString().toIntOrNull()
            }
        }
        return Triple(name, short, score)
    }

    fun parseScoreboard(json: String, league: String): List<Match> {
        val root = JSONObject(json)
        val leagueName = root.optJSONArray("leagues").objects().firstOrNull()?.optString("name").orEmpty()
        return root.optJSONArray("events").objects().mapNotNull { e ->
            val comp = e.optJSONArray("competitions").objects().firstOrNull() ?: return@mapNotNull null
            val teams = comp.optJSONArray("competitors").objects()
            val h = teams.firstOrNull { it.optString("homeAway") == "home" } ?: teams.getOrNull(0)
            val a = teams.firstOrNull { it.optString("homeAway") == "away" } ?: teams.getOrNull(1)
            val (hn, hs, hsc) = team(h)
            val (an, ans, asc) = team(a)
            val type = (comp.optJSONObject("status") ?: e.optJSONObject("status"))?.optJSONObject("type")
            val state = type?.optString("state").orEmpty().ifEmpty { "pre" }
            Match(
                id = e.optString("id"), league = league, leagueName = leagueName,
                home = hn, away = an, homeShort = hs, awayShort = ans,
                homeScore = if (state == "pre") null else hsc, awayScore = if (state == "pre") null else asc,
                state = state, detail = type?.optString("shortDetail").orEmpty().ifEmpty { type?.optString("detail").orEmpty() },
                start = parseDate(e.optString("date")),
            )
        }
    }

    private val assistText = Regex("Assisted by ([^.]+?)(?: with | following |\\.|$)", RegexOption.IGNORE_CASE)

    private fun stat(stats: JSONArray?, vararg names: String): Int {
        for (s in stats.objects()) {
            if (s.optString("name") in names) {
                val v = s.optDouble("value", Double.NaN)
                return if (!v.isNaN()) v.toInt() else s.optString("displayValue").toDoubleOrNull()?.toInt() ?: 0
            }
        }
        return 0
    }

    private fun subbedIn(o: JSONObject): Boolean = when (val s = o.opt("subbedIn")) {
        is Boolean -> s
        is JSONObject -> s.optBoolean("didSub")
        else -> false
    }

    /** Buts / passes des joueurs algériens et leur fiche de match. */
    fun parseSummary(json: String, players: List<Player>): Summary {
        val root = JSONObject(json)
        val found = HashMap<String, String>() // nom normalisé -> nom affiché, joueurs algériens du match
        val lines = ArrayList<Line>()
        for (r in root.optJSONArray("rosters").objects()) {
            val home = r.optString("homeAway") == "home"
            val teamName = r.optJSONObject("team")?.optString("displayName").orEmpty()
            for (p in r.optJSONArray("roster").objects()) {
                val ath = p.optJSONObject("athlete") ?: continue
                val name = ath.optString("displayName")
                val known = find(name, players)
                if (known == null && !isAlgerian(ath)) continue
                val shown = known?.name ?: name
                found[norm(name)] = shown
                val st = p.optJSONArray("stats")
                val starter = p.optBoolean("starter")
                val played = starter || subbedIn(p) || stat(st, "appearances") > 0
                lines += Line(
                    player = shown, team = teamName, home = home, starter = starter, played = played,
                    goals = stat(st, "totalGoals", "goals"), assists = stat(st, "goalAssists", "assists"),
                    shots = stat(st, "totalShots", "shots"), shotsOnTarget = stat(st, "shotsOnTarget"),
                    saves = stat(st, "saves"), yellow = stat(st, "yellowCards"), red = stat(st, "redCards"),
                )
            }
        }
        fun who(name: String?): String? {
            if (name.isNullOrBlank()) return null
            return found[norm(name)] ?: find(name, players)?.name
        }
        val actions = ArrayList<Action>()
        for (k in root.optJSONArray("keyEvents").objects()) {
            val type = k.optJSONObject("type")?.optString("text").orEmpty()
            val t = type.lowercase(Locale.ROOT)
            val goal = k.optBoolean("scoringPlay") || (t.contains("goal") && !t.contains("disallowed")) || (t.contains("penalty") && t.contains("scored"))
            if (!goal || t.contains("own") || t.contains("miss") || t.contains("saved")) continue
            val parts = k.optJSONArray("participants").objects().map { it.optJSONObject("athlete")?.optString("displayName").orEmpty() }
            val text = k.optString("text")
            val scorer = parts.getOrNull(0)
            val assist = parts.getOrNull(1)?.takeIf { it.isNotBlank() } ?: assistText.find(text)?.groupValues?.get(1)?.trim()
            val minute = k.optJSONObject("clock")?.optString("displayValue").orEmpty()
            val teamName = k.optJSONObject("team")?.optString("displayName").orEmpty()
            val id = k.optString("id").ifEmpty { "$minute$scorer" }
            val penalty = t.contains("penalty")
            who(scorer)?.let { actions += Action(id, false, it, teamName, minute, penalty) }
            who(assist)?.let { actions += Action(id, true, it, teamName, minute, false) }
        }
        return Summary(actions, lines)
    }

    /**
     * Note sur 10 estimée par FaouziTV à partir des stats du match (la source n'a pas de note officielle).
     * null si le joueur n'est pas entré en jeu.
     */
    fun rating(l: Line, teamGoals: Int?, otherGoals: Int?): Double? {
        if (!l.played) return null
        var r = if (l.starter) 6.0 else 6.2
        r += 1.3 * l.goals + 0.9 * l.assists
        r += 0.25 * l.shotsOnTarget + 0.05 * (l.shots - l.shotsOnTarget).coerceAtLeast(0)
        r += 0.3 * l.saves
        r -= 0.4 * l.yellow + 1.8 * l.red
        if (teamGoals != null && otherGoals != null) {
            r += when {
                teamGoals > otherGoals -> 0.3
                teamGoals < otherGoals -> -0.3
                else -> 0.0
            }
        }
        return Math.round(r.coerceIn(3.0, 10.0) * 10) / 10.0
    }

    /**
     * Le programme regardé en ce moment est-il ce match ? (anti-spoiler)
     * On cherche le nom court d'une des deux équipes dans le titre / la description du programme ou le nom de la chaîne.
     */
    fun isWatching(m: Match, texts: List<String>): Boolean {
        val hay = " " + texts.joinToString(" ") { norm(it) } + " "
        if (hay.isBlank()) return false
        val names = listOf(m.homeShort, m.awayShort, m.home, m.away).map(::norm).filter { it.length >= 3 }.distinct()
        return names.any { hay.contains(" $it ") }
    }
}
