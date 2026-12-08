package com.faouzi.tv.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.faouzi.tv.FaouziApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

/**
 * Suivi des Fennecs pendant que l'appli est ouverte : matchs du jour et de la veille des grands championnats,
 * buts / passes décisives des joueurs algériens (alerte à l'écran), fiche et note estimée après le match.
 * Pas d'alerte pour le match que l'on regarde (direct, pause ou différé) : pas de spoiler.
 */
object Fennecs {
    /** Championnats et coupes suivis (codes ESPN). Un code inconnu est simplement ignoré. */
    val LEAGUES = listOf(
        "fifa.world", "fifa.worldq.caf", "caf.nations", "fifa.friendly", "fifa.arab",
        "uefa.champions", "uefa.europa", "uefa.europa.conf", "caf.champions",
        "fra.1", "fra.2", "fra.coupe_de_france", "eng.1", "eng.2", "eng.fa", "eng.league_cup",
        "esp.1", "esp.2", "esp.copa_del_rey", "ita.1", "ita.2", "ita.coppa_italia", "ger.1", "ger.2", "ger.dfb_pokal",
        "por.1", "ned.1", "bel.1", "sui.1", "tur.1", "sco.1", "den.1", "aut.1", "gre.1",
        "ksa.1", "qat.1", "uae.1",
    )

    class Card(val match: FennecsData.Match, val summary: FennecsData.Summary?, val hidden: Boolean)

    class Alert(val title: String, val text: String)

    /** Matchs avec au moins un joueur algérien (pour l'onglet). */
    var cards by mutableStateOf<List<Card>>(emptyList())
        private set
    var status by mutableStateOf("Recherche des matchs…")
        private set
    var updatedAt by mutableStateOf(0L)
        private set
    /** Alerte affichée par-dessus l'appli (but / passe d'un Fennec). */
    var alert by mutableStateOf<Alert?>(null)

    /** Onglet Fennecs ouvert : on rafraîchit plus souvent. */
    @Volatile var tabVisible = false

    private val players by lazy {
        try {
            FennecsData.parsePlayers(FaouziApp.instance.assets.open("fennecs.txt").bufferedReader().readText())
        } catch (_: Exception) { emptyList() }
    }
    private val summaries = ConcurrentHashMap<String, Pair<Long, FennecsData.Summary?>>()
    private val pending = ArrayDeque<Alert>()
    private var matches: List<FennecsData.Match> = emptyList()
    private var boardsAt = 0L

    private fun get(url: String): String? = try {
        XtreamApi.http.newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use { r ->
            if (r.isSuccessful) r.body?.string() else null
        }
    } catch (_: Exception) { null }

    private fun day(offset: Int): String {
        val f = SimpleDateFormat("yyyyMMdd", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("Europe/Paris") }
        return f.format(System.currentTimeMillis() + offset * 86_400_000L)
    }

    private suspend fun loadBoards(): List<FennecsData.Match> = coroutineScope {
        val dates = "${day(-1)}-${day(0)}"
        LEAGUES.map { lg ->
            async(Dispatchers.IO) {
                val json = get("https://site.api.espn.com/apis/site/v2/sports/soccer/$lg/scoreboard?dates=$dates&limit=100")
                    ?: return@async emptyList()
                try { FennecsData.parseScoreboard(json, lg) } catch (_: Exception) { emptyList() }
            }
        }.awaitAll().flatten().distinctBy { it.id }
    }

    private fun summary(m: FennecsData.Match): FennecsData.Summary? {
        val json = get("https://site.api.espn.com/apis/site/v2/sports/soccer/${m.league}/summary?event=${m.id}") ?: return null
        return try { FennecsData.parseSummary(json, players) } catch (_: Exception) { null }
    }

    /** Textes du programme regardé (chaîne + guide), vide si on ne regarde pas le Direct. */
    private suspend fun watchingTexts(): List<String> {
        val app = FaouziApp.instance
        val ch = withContext(Dispatchers.Main) { app.live.current } ?: return emptyList()
        val now = System.currentTimeMillis()
        val epg = try { app.catalog.epg(ch.id) } catch (_: Exception) { emptyList() }
        val cur = epg.filter { it.start <= now + 5 * 60_000 && it.end > now - 5 * 60_000 }
        return listOf(ch.name) + cur.flatMap { listOf(it.title, it.description) }
    }

    private fun prefs() = FaouziApp.instance.getSharedPreferences("fennecs", Context.MODE_PRIVATE)

    /** Boucle de suivi, tant que l'écran principal est ouvert. */
    suspend fun run() {
        delay(8_000)
        while (true) {
            val anyLive = try { refresh() } catch (_: Exception) { false }
            val wait = when {
                anyLive -> 60_000L
                tabVisible -> 3 * 60_000L
                else -> 10 * 60_000L
            }
            var waited = 0L
            while (waited < wait) {
                delay(5_000); waited += 5_000
                if (tabVisible && System.currentTimeMillis() - updatedAt > 3 * 60_000L) break
            }
        }
    }

    /** Rafraîchit tout ; vrai s'il y a un match en cours avec un Fennec. */
    suspend fun refresh(): Boolean = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (now - boardsAt > 5 * 60_000L || matches.isEmpty() || matches.any { it.state == "in" }) {
            val list = loadBoards()
            if (list.isEmpty() && matches.isEmpty()) {
                withContext(Dispatchers.Main) { status = "Source foot injoignable pour le moment, nouvel essai bientôt" }
                return@withContext false
            }
            if (list.isNotEmpty()) { matches = list; boardsAt = now }
        }
        // Résumés : en cours toutes les minutes (si un Fennec joue) ou toutes les 10 min (découverte),
        // terminés une fois, à venir jamais
        val todo = matches.filter { m ->
            if (m.state == "pre") return@filter false
            val c = summaries[m.id] ?: return@filter true
            val hasFennec = c.second?.lines?.isNotEmpty() == true
            when (m.state) {
                "in" -> now - c.first > (if (hasFennec) 55_000L else 10 * 60_000L)
                // Terminé : on relit tant que la fiche n'a pas pu être lue, ou si elle date d'avant la fin du match
                else -> (c.second == null && now - c.first > 10 * 60_000L) ||
                    (c.first < m.start + 135 * 60_000L && now - c.first > 5 * 60_000L)
            }
        }
        coroutineScope {
            todo.chunked(6).forEach { chunk ->
                chunk.map { m -> async { summaries[m.id] = System.currentTimeMillis() to summary(m) } }.awaitAll()
            }
        }
        val texts = watchingTexts()
        val seen = prefs().getStringSet("seen", emptySet())!!.toMutableSet()
        val newAlerts = ArrayList<Alert>()
        val out = ArrayList<Card>()
        var anyLive = false
        for (m in matches.sortedWith(compareBy<FennecsData.Match>({ it.state != "in" }, { -it.start }))) {
            val s = summaries[m.id]?.second ?: continue
            if (s.lines.isEmpty() && s.actions.isEmpty()) continue
            val watchingNow = texts.isNotEmpty() && FennecsData.isWatching(m, texts)
            if (m.state == "in") anyLive = true
            for (a in s.actions) {
                val key = "${m.id}:${a.eventId}:${a.assist}:${a.player}"
                if (key in seen) continue
                seen += key
                // Pas d'alerte pour un match terminé depuis longtemps (ouverture de l'appli le lendemain)
                val recent = m.state == "in" || now - m.start < 3 * 3600_000L
                if (watchingNow || !recent) continue
                val what = if (a.assist) "🅰️ Passe décisive de ${a.player}" else "⚽ BUT de ${a.player}${if (a.penalty) " (penalty)" else ""} !"
                newAlerts += Alert("$what 🇩🇿", "${m.home} ${m.score} ${m.away}  ·  ${a.minute}")
            }
            // Caché tant qu'on regarde ce match (direct, pause ou différé)
            out += Card(m, s, hidden = watchingNow)
        }
        prefs().edit().putStringSet("seen", seen.toList().takeLast(500).toSet()).apply()
        withContext(Dispatchers.Main) {
            cards = out
            updatedAt = System.currentTimeMillis()
            status = if (out.isEmpty()) "Aucun Fennec sur le terrain aujourd'hui ou hier pour le moment" else ""
            pending.addAll(newAlerts)
            if (alert == null) alert = pending.removeFirstOrNull()
        }
        anyLive
    }

    /** Alerte suivante (appelé quand la précédente disparaît). */
    fun nextAlert() { alert = pending.removeFirstOrNull() }
}
