package com.faouzi.tv.util

/**
 * Rangement des chaînes françaises : numéro TNT (ordre de la télécommande) et thème.
 * Tout se déduit du nom de la chaîne (et, à défaut, du nom de sa catégorie).
 */
object ChannelSort {

    /** Thèmes, dans l'ordre d'affichage. */
    enum class Theme(val id: String, val label: String) {
        TNT("t:tnt", "📺 TNT (1 à 26)"),
        INFO("t:info", "📰 Info"),
        SPORT("t:sport", "⚽ Sport"),
        CINEMA("t:cinema", "🎬 Cinéma"),
        SERIES("t:series", "🎞 Séries"),
        DOCS("t:docs", "🌿 Découverte"),
        MUSIC("t:music", "🎵 Musique"),
        OTHER("t:other", "🎭 Divertissement et autres"),
    }

    /** Numérotation TNT nationale (juillet 2026). Noms simplifiés, sans espaces. */
    private val tnt: Map<String, Int> = buildMap {
        fun n(num: Int, vararg names: String) = names.forEach { put(it, num) }
        n(1, "tf1")
        n(2, "france2")
        n(3, "france3")
        n(4, "france4")
        n(5, "france5")
        n(6, "m6")
        n(7, "arte")
        n(8, "lcp", "publicsenat", "lcppublicsenat", "lcpan", "lcpassembleenationale")
        n(9, "w9")
        n(10, "tmc")
        n(11, "tfx")
        n(12, "gulli")
        n(13, "bfmtv", "bfm")
        n(14, "cnews")
        n(15, "lci")
        n(16, "franceinfo", "franceinfotv")
        n(17, "cstar")
        n(18, "t18")
        n(19, "novo19")
        n(20, "tf1seriesfilms", "tf1seriefilms", "tf1seriesfilm")
        n(21, "lequipe", "lequipetv", "lequipe21", "equipe")
        n(22, "6ter")
        n(23, "rmcstory")
        n(24, "rmcdecouverte")
        n(25, "rmclife", "cherie25")
        n(26, "parispremiere")
    }

    private val prefix = Regex("""^\s*[|\[(]?\s*(fr|fra|french|vf)\s*[|:\])\-]+\s*""", RegexOption.IGNORE_CASE)
    private val prefixSpace = Regex("""^\s*fr\s+""", RegexOption.IGNORE_CASE)
    private val brackets = Regex("""[\[(][^\])]*[\])]""")
    private val tags = Regex(
        """\b(hd|fhd|uhd|sd|4k|8k|hevc|h265|h264|hdr|raw|backup|vip|ultra|1080p?|720p?|50fps|60fps|fps|direct|live|tnt|multi|low|secours|alt|server|srv|bkp|source|orig|original)\b""",
        RegexOption.IGNORE_CASE,
    )

    /** « |FR| TF1 FHD (backup) » → « tf1 ». */
    fun baseName(name: String): String = SearchMatch.compact(baseWords(name))

    /** Comme [baseName] mais mots séparés (« tf1 2 »). NFKC : « ² » → « 2 », « ᴴᴰ » → « HD », « ⁴ᴷ » → « 4K ». */
    private fun baseWords(name: String): String {
        var s = java.text.Normalizer.normalize(name.replace('ᴴ', 'h').replace('ᴰ', 'd'), java.text.Normalizer.Form.NFKC)
        s = prefix.replace(s, "")
        s = prefixSpace.replace(s, "")
        s = brackets.replace(s, " ")
        s = tags.replace(s, " ")
        // « Canal+ » / « Canal Plus » → « canalplus »
        s = s.replace("+", " plus ")
        return SearchMatch.simplify(s).trim()
    }

    /**
     * Clé qui regroupe toutes les versions d'une même chaîne : les chaînes TNT par leur numéro (TF1, « TF1 FHD ² »,
     * « FR: TF1 (backup) 3 »… = une seule TF1), les autres par leur nom simplifié.
     */
    fun groupKey(name: String): String = tntNumber(name)?.let { "tnt:$it" } ?: baseName(name)

    private fun tag(name: String, vararg t: String) =
        Regex("""(?<![a-z0-9])(${t.joinToString("|")})(?![a-z0-9])""", RegexOption.IGNORE_CASE).containsMatchIn(name.replace('ᴴ', 'h').replace('ᴰ', 'd'))

    /** Étiquette de qualité d'une version de chaîne. */
    fun qualityLabel(name: String): String = when {
        tag(name, "backup", "secours", "low", "alt") -> "Secours"
        tag(name, "fhd", "1080p?", "full ?hd") -> "Full HD"
        tag(name, "4k", "uhd", "2160p?") -> "4K"
        tag(name, "hd", "720p?") -> "HD"
        tag(name, "sd") -> "SD"
        else -> "Standard"
    }

    /**
     * Ordre de préférence (plus haut = lancé d'abord) : Full HD, HD, 4K, standard, SD, secours.
     * La 4K passe après la HD car ces flux coupent plus souvent chez les fournisseurs.
     */
    fun qualityRank(name: String): Int = when (qualityLabel(name)) {
        "Full HD" -> 5; "HD" -> 4; "4K" -> 3; "Standard" -> 2; "SD" -> 1; else -> 0
    }

    /** Numéro TNT de la chaîne, ou null si ce n'est pas une chaîne TNT nationale. */
    fun tntNumber(name: String): Int? {
        val w = baseWords(name)
        tnt[SearchMatch.compact(w)]?.let { return it }
        // « tf1 2 », « m6 3 » : numéro de serveur en plus à la fin (mais « france 2 » reste France 2)
        val m = trailingNum.find(w) ?: return null
        return tnt[SearchMatch.compact(w.substring(0, m.range.first))]
    }
    private val trailingNum = Regex("""\s\d{1,2}$""")

    private fun has(s: String, vararg keys: String) = keys.any { s.contains(it) }

    /** Thème principal d'une chaîne (hors « TNT », qui se cumule avec un thème). */
    fun theme(name: String, categoryName: String = ""): Theme {
        val n = baseName(name)
        byName(n)?.let { return it }
        val c = SearchMatch.compact(SearchMatch.simplify(categoryName))
        return byName(c) ?: Theme.OTHER
    }

    private fun byName(s: String): Theme? = when {
        s.isEmpty() -> null
        has(s, "sport", "bein", "eurosport", "lequipe", "equipe", "foot", "dazn", "golf", "automoto", "infosport", "ligue1", "rugby", "tennis", "olympia", "motorsport", "tracesport") -> Theme.SPORT
        has(s, "bfm", "cnews", "lci", "franceinfo", "euronews", "france24", "i24", "lcp", "publicsenat", "info", "news", "tv5monde") -> Theme.INFO
        has(s, "cine", "film", "movie", "canalplus", "ocs", "tcm", "paramount", "warner", "actionhd", "action", "studiocanal", "filmo") -> Theme.CINEMA
        has(s, "serie", "ab1", "syfy", "13eme", "13erue", "polar", "comedie", "novela", "teva", "rtl9", "ab3") -> Theme.SERIES
        has(s, "decouverte", "discovery", "natgeo", "nationalgeographic", "histoire", "history", "planete", "ushuaia", "animaux", "science", "voyage", "trek", "seasons", "chasse", "peche", "museum", "arte", "docu", "investigation", "crime", "explore") -> Theme.DOCS
        has(s, "music", "musique", "mtv", "mcm", "trace", "m6music", "nrjhits", "mezzo", "melody", "clubbing", "djazz", "cstar", "rfm", "funradio", "bblack") -> Theme.MUSIC
        else -> null
    }
}
