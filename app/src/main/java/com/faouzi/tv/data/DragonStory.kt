package com.faouzi.tv.data

internal object DragonStory {
    private const val EXTRA = 6
    private val annotations = Regex("""(?:\s*\((?:19|20)\d\d\)|\s*\[(?:VF|VOSTFR|VO|MULTI|HD|FHD|4K)\]|\s*\((?:VF|VOSTFR|VO|MULTI|HD|FHD|4K)\))\s*$""", RegexOption.IGNORE_CASE)
    private val otherTitles = Regex("""^dragonball(?:z|super|daima|gt|kai|heroes|sd|evolution|af|absolon|deliverance|legends|histoire|story|special|battle|episode|new|chronicles).*""")
    private fun titleKey(input: String): String {
        var title = input.trim()
        while (true) {
            val trimmed = title.replace(annotations, "").trim()
            if (title == trimmed) return Studios.key(title)
            title = trimmed
        }
    }

    /** Parcours de visionnage par grands arcs, sans couper les épisodes de l’épilogue de Z. */
    fun rank(title: String): Int? = when (val key = titleKey(title)) {
        "dragonball", "dragonballclassic", "dragonballoriginal" -> 0
        "dragonballz", "dbz", "dragonballzuncut", "dragonballzremastered", "dragonballzintegrale" -> null
        "dragonballzkai", "dragonballkai", "dbzkai", "dragonballzthefinalchapters", "dragonballzkaithefinalchapters" -> 2
        "dragonballdaima" -> 3
        "dragonballsuper", "dbs" -> 4
        "dragonballgt", "dbgt" -> 5
        else -> if (otherTitles.matches(key) || key.startsWith("superdragonballheroes")) EXTRA else null
    }

    fun series(items: Iterable<VodItem>, languageOrder: List<String>): List<VodItem> {
        val languages = languageOrder.withIndex().associate { it.value to it.index }
        return items.asSequence()
            .filter { it.type == ContentType.SERIES && it.id > 0 }
            .mapNotNull { item -> (rank(item.title) ?: rank(item.name))?.let { item to it } }
            .sortedWith(compareBy<Pair<VodItem, Int>> { it.second }
                .thenBy { if (it.second == EXTRA) it.first.yearInt.takeIf { y -> y > 0 } ?: Int.MAX_VALUE else 0 }
                .thenBy { if (it.first.lang == "FR") -1 else languages[it.first.lang] ?: Int.MAX_VALUE }
                .thenBy { it.first.image == null }
                .thenBy { it.first.id })
            .distinctBy { (item, rank) ->
                if (rank != EXTRA) rank.toString()
                else item.norm.ifBlank { titleKey(item.title) }
            }
            .map { it.first }
            .toList()
    }

    fun label(item: VodItem): String = when (rank(item.title) ?: rank(item.name)) {
        2 -> "Version courte de Dragon Ball Z"
        5 -> "Suite alternative"
        EXTRA -> "Série dérivée · hors parcours principal"
        else -> "Parcours principal"
    }

    fun orderedEpisodes(items: Iterable<Episode>): List<Episode> = items.sortedWith(
        compareBy<Episode> { it.season == 0 }.thenBy { it.season }.thenBy { it.episodeNum }
    )
}
