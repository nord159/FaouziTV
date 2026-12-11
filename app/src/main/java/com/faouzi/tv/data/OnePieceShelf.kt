package com.faouzi.tv.data

internal object OnePieceShelf {
    private val annotations = Regex("""(?:\s*\((?:19|20)\d\d\)|\s*\[(?:VF|VOSTFR|VO|MULTI|HD|FHD|4K)\]|\s*\((?:VF|VOSTFR|VO|MULTI|HD|FHD|4K)\))\s*$""", RegexOption.IGNORE_CASE)
    private val related = Regex("""(?i)^one[\s._-]*piece(?:[\s:._—–-]+).+""")
    private fun titleKey(input: String): String {
        var title = input.trim()
        while (true) {
            val trimmed = title.replace(annotations, "").trim()
            if (title == trimmed) return Studios.key(title)
            title = trimmed
        }
    }

    /** Années de lancement : Toei (1999) et Netflix (2023) ; sinon pas de déduction forcée. */
    fun rank(title: String, year: Int): Int? = when (val key = titleKey(title)) {
        "onepieceanime", "onepiece1999", "wanpisu", "ワンピース" -> 0
        "onepieceliveaction", "onepiecenetflix", "onepiece2023" -> 1
        "onepiece" -> when (year) { 1999 -> 0; 2023 -> 1; else -> 2 }
        "theonepiece" -> 2
        else -> if (related.matches(title.trim())) 2 else null
    }

    fun series(items: Iterable<VodItem>, languageOrder: List<String>): List<VodItem> {
        val languages = languageOrder.withIndex().associate { it.value to it.index }
        return items.asSequence()
            .filter { it.type == ContentType.SERIES && it.id > 0 }
            .mapNotNull { item -> (rank(item.title, item.yearInt) ?: rank(item.name, item.yearInt))?.let { item to it } }
            .sortedWith(compareBy<Pair<VodItem, Int>> { it.second }
                .thenBy { if (it.second == 2) it.first.yearInt.takeIf { y -> y > 0 } ?: Int.MAX_VALUE else 0 }
                .thenBy { if (it.first.lang == "FR") -1 else languages[it.first.lang] ?: Int.MAX_VALUE }
                .thenBy { it.first.image == null }
                .thenBy { it.first.id })
            .distinctBy { (item, rank) ->
                if (rank != 2) rank.toString() else "other:${titleKey(item.title)}:${item.yearInt}"
            }.map { it.first }.toList()
    }

    fun label(item: VodItem): String = when (rank(item.title, item.yearInt) ?: rank(item.name, item.yearInt)) {
        0 -> "Série animée"
        1 -> "Série en prises de vues réelles"
        else -> "Autre version ou série"
    }
}
