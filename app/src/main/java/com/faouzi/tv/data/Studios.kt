package com.faouzi.tv.data

/**
 * Dessins animés classés par studio (Disney, Pixar, DreamWorks…) : liste de titres dans `assets/studios.txt`
 * (français + titre original + année), reconnus dans le catalogue du fournisseur par leur titre.
 */
class Studios(text: String) {
    data class Studio(val id: String, val label: String)
    private class Entry(val studio: Studio, val year: Int)

    val studios = ArrayList<Studio>()
    private val byKey = HashMap<String, MutableList<Entry>>()

    init {
        var cur: Studio? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#")) {
                val p = line.substring(1).split('|')
                cur = Studio(p[0].trim(), p.getOrElse(1) { p[0] }.trim()).also { studios += it }
                continue
            }
            val s = cur ?: continue
            val p = line.split('|')
            val year = p[0].trim().toIntOrNull() ?: 0
            for (t in p.drop(1)) {
                val k = key(t)
                if (k.isNotEmpty()) byKey.getOrPut(k) { ArrayList() }.add(Entry(s, year))
            }
        }
    }

    /** Studio du titre, ou null. [isCartoon] : le fournisseur le range déjà en animation / famille. */
    fun studioOf(title: String, year: Int, isCartoon: Boolean): Studio? {
        val k = key(title)
        val entries = byKey[k] ?: return null
        for (e in entries) {
            // Même titre qu'un film « en vrai » (remake, homonyme) : l'année tranche quand on la connaît
            if (year > 0 && e.year > 0 && kotlin.math.abs(year - e.year) > 1) continue
            // Titre court sans année (« Soul », « Rio »…) : seulement s'il est rangé en animation / famille
            if (year == 0 && k.length <= 6 && !isCartoon) continue
            return e.studio
        }
        return null
    }

    companion object {
        private val marks = Regex("\\p{Mn}+")

        /** « Monstres & Cie » = « monstres et cie » = « MONSTRES ET CIE » : lettres et chiffres seulement. */
        fun key(s: String): String {
            val n = java.text.Normalizer.normalize(s.lowercase().replace("&", " et "), java.text.Normalizer.Form.NFD)
            return marks.replace(n, "").replace("œ", "oe").filter { it.isLetterOrDigit() }
        }
    }
}
