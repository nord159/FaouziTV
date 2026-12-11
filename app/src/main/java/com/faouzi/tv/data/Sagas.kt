package com.faouzi.tv.data

/**
 * Sagas (Dragon Ball, Naruto, Star Wars, Shrek…) : toutes les parties (séries et films) d'une même histoire,
 * dans l'ordre, lues dans `assets/sagas.txt`. L'application en fait une seule « grande série » : une rangée
 * avec tous les épisodes à la suite, et la lecture enchaîne d'une partie à la suivante.
 *
 * Format : `#id|Nom|kids ou manga` (`//` = commentaire), puis une ligne par partie : `S` (série) ou `F` (film) `|année|titre|autre titre…`.
 */
class Sagas(text: String) {
    data class Part(val type: ContentType, val year: Int, val title: String)
    data class Saga(val id: String, val label: String, val tab: String, val parts: List<Part>)

    val sagas = ArrayList<Saga>()
    private class Ref(val saga: Saga, val index: Int)
    private val byKey = HashMap<String, MutableList<Ref>>()

    init {
        var id = ""; var label = ""; var tab = ""
        var parts = ArrayList<Part>()
        val pending = ArrayList<Pair<Int, List<String>>>()
        fun flush() {
            if (id.isEmpty() || parts.isEmpty()) return
            val s = Saga(id, label, tab, parts)
            sagas += s
            for ((i, titles) in pending) for (t in titles) {
                val k = Studios.key(t)
                if (k.isNotEmpty()) byKey.getOrPut(k) { ArrayList() }.add(Ref(s, i))
            }
        }
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("//")) continue
            if (line.startsWith("#")) {
                flush()
                val p = line.substring(1).split('|').map { it.trim() }
                id = p[0]; label = p.getOrElse(1) { p[0] }; tab = p.getOrElse(2) { "kids" }
                parts = ArrayList(); pending.clear()
                continue
            }
            val p = line.split('|').map { it.trim() }
            if (p.size < 3) continue
            val type = if (p[0].equals("F", true)) ContentType.MOVIE else ContentType.SERIES
            pending += parts.size to p.drop(2)
            parts += Part(type, p[1].toIntOrNull() ?: 0, p[2])
        }
        flush()
    }

    /** Saga et numéro de partie d'un titre du catalogue, ou null. */
    fun find(type: ContentType, title: String, year: Int): Pair<Saga, Int>? {
        val refs = byKey[Studios.key(title)] ?: return null
        for (r in refs) {
            val part = r.saga.parts[r.index]
            if (part.type != type) continue
            // Même titre, autre époque (remake, homonyme) : l'année tranche quand on la connaît
            if (year > 0 && part.year > 0 && kotlin.math.abs(year - part.year) > 1) continue
            return r.saga to r.index
        }
        return null
    }

    fun byId(id: String) = sagas.firstOrNull { it.id == id }
}
