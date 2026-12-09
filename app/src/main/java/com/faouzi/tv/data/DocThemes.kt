package com.faouzi.tv.data

import java.text.Normalizer
import java.util.Locale

/** Thèmes de l'onglet Documentaires, devinés à partir du titre, du résumé et du genre. */
object DocThemes {
    class Theme(val id: String, val label: String, val words: Regex)

    private fun r(vararg w: String) = Regex("\\b(" + w.joinToString("|") + ")")

    val category = Regex("docu", RegexOption.IGNORE_CASE)

    val themes = listOf(
        Theme("maghreb", "🇩🇿 Algérie & Maghreb", r("algeri", "alger\\b", "maghreb", "maroc", "marocain", "tunisi", "sahara", "kabyl", "oran\\b", "constantine", "harki", "fln\\b", "berbere", "amazigh", "casbah")),
        Theme("histoire", "🏛️ Histoire", r("histoire", "historique", "guerre", "nazi", "hitler", "empire", "napoleon", "moyen age", "pharaon", "egypte ancienne", "rome antique", "antiquite", "civilisation", "revolution", "colonis", "history", "war\\b", "ww2", "ww1")),
        Theme("nature", "🦁 Nature & animaux", r("animal", "animaux", "nature", "ocean", "faune", "sauvage", "wildlife", "requin", "oiseau", "foret", "jungle", "savane", "banquise", "baleine", "lion", "planet earth", "our planet")),
        Theme("science", "🚀 Sciences & espace", r("science", "espace", "univers", "cosmos", "astronom", "nasa", "galaxie", "etoile", "technolog", "cerveau", "medecine", "intelligence artificielle", "robot", "invention", "space\\b")),
        Theme("enquetes", "🔎 Enquêtes & faits divers", r("crime", "criminel", "enquete", "meurtre", "tueur", "affaire", "police", "mafia", "prison", "serial", "disparition", "assassin", "true crime", "cartel", "escroc", "arnaque")),
        Theme("sport", "⚽ Sport", r("football", "sport", "boxe", "nba", "formule 1", "\\bf1\\b", "olympi", "athlete", "tennis", "cyclisme", "zidane", "messi", "ronaldo", "mbappe", "coupe du monde", "champion")),
        Theme("societe", "🌍 Société & monde", r("societe", "politique", "pauvrete", "migrant", "religion", "islam", "argent", "economie", "climat", "ecologie", "jeunesse", "banlieue", "famille", "femmes")),
        Theme("musique", "🎵 Musique & célébrités", r("musique", "concert", "rappeur", "\\brap\\b", "chanteur", "chanteuse", "legende", "biographie", "portrait", "star\\b", "icone", "music")),
        Theme("voyage", "✈️ Voyages & découvertes", r("voyage", "aventure", "decouverte", "tour du monde", "route", "pays", "travel", "explor", "montagne", "desert", "ile\\b")),
    )

    private fun norm(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), " ")

    fun text(item: VodItem): String = " " + norm(item.title + " " + item.name + " " + item.plot + " " + item.genre) + " "

    private val cache = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()

    /** Thèmes d'un titre (calculés une fois). */
    fun themesOf(item: VodItem): Set<String> = cache.getOrPut(item.key) {
        val t = text(item)
        themes.filter { it.words.containsMatchIn(t) }.map { it.id }.toSet()
    }

    fun matches(t: Theme, item: VodItem): Boolean = t.id in themesOf(item)

    /** Un documentaire bien noté, le même toute la journée, différent chaque jour. */
    fun ofTheDay(pool: List<VodItem>, day: Long = System.currentTimeMillis() / 86_400_000L): VodItem? {
        val good = pool.filter { it.type == ContentType.MOVIE && (it.rating >= 6.5) }.sortedBy { it.norm.ifEmpty { it.name } }
        val list = good.ifEmpty { pool.sortedBy { it.norm.ifEmpty { it.name } } }
        if (list.isEmpty()) return null
        return list[(day % list.size).toInt()]
    }
}
