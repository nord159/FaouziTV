package com.faouzi.tv.data

import java.text.Normalizer

/** Détection des langues (préfixes de catégories) et des genres. */
object Tags {

    private val aliases = mapOf(
        "FR" to "FR", "FRA" to "FR", "FRE" to "FR", "FRENCH" to "FR", "VF" to "FR", "VFF" to "FR", "VFQ" to "FR", "TRUEFRENCH" to "FR",
        "EN" to "EN", "ENG" to "EN", "UK" to "EN", "US" to "EN", "USA" to "EN", "VO" to "EN", "ENGLISH" to "EN",
        "VOSTFR" to "VOSTFR", "VOST" to "VOSTFR", "MULTI" to "MULTI", "MULTISUB" to "MULTI",
        "AR" to "AR", "ARA" to "AR", "ARAB" to "AR", "ARABIC" to "AR",
        "IN" to "IN", "IND" to "IN", "INDIA" to "IN", "HINDI" to "IN", "HI" to "IN", "TAMIL" to "IN",
        "TR" to "TR", "TUR" to "TR", "TURK" to "TR", "DE" to "DE", "GER" to "DE", "ES" to "ES", "ESP" to "ES", "SPA" to "ES",
        "IT" to "IT", "ITA" to "IT", "PT" to "PT", "POR" to "PT", "BR" to "PT", "NL" to "NL", "PL" to "PL", "RU" to "RU",
        "AF" to "AF", "AFR" to "AF", "AFRICA" to "AF", "KU" to "KU", "PK" to "PK", "EXYU" to "EXYU", "AL" to "AL", "ALB" to "AL",
        "RO" to "RO", "GR" to "GR", "SE" to "SE", "NO" to "NO", "DK" to "DK", "FI" to "FI", "IR" to "IR", "PER" to "IR",
        "CN" to "CN", "KR" to "KR", "JP" to "JP", "LAT" to "LAT", "LATINO" to "LAT", "BE" to "BE", "CH" to "CH", "CA" to "CA", "QC" to "CA",
        "SC" to "SC", "NORDIC" to "SC", "SCANDI" to "SC", "SCAND" to "SC",
        "4K" to "4K", "UHD" to "4K",
    )

    val langNames = mapOf(
        "FR" to "Français (VF)", "SC" to "Scandinave", "EN" to "Anglais (VO)", "VOSTFR" to "VOSTFR", "MULTI" to "Multi-langues",
        "AR" to "Arabe", "IN" to "Indien", "TR" to "Turc", "DE" to "Allemand", "ES" to "Espagnol", "IT" to "Italien",
        "PT" to "Portugais", "NL" to "Néerlandais", "PL" to "Polonais", "RU" to "Russe", "AF" to "Afrique", "KU" to "Kurde",
        "PK" to "Pakistan", "EXYU" to "Ex-Yougoslavie", "AL" to "Albanais", "RO" to "Roumain", "GR" to "Grec",
        "SE" to "Suédois", "NO" to "Norvégien", "DK" to "Danois", "FI" to "Finnois", "IR" to "Persan", "CN" to "Chinois",
        "KR" to "Coréen", "JP" to "Japonais", "LAT" to "Latino", "BE" to "Belgique", "CH" to "Suisse", "CA" to "Canada / Québec",
        "4K" to "4K / UHD", "" to "Sans langue indiquée",
    )

    val defaultLangs = setOf("FR", "EN", "VOSTFR", "")

    /**
     * Copie de NORDINE : on ne retire que la **pornographie**. Les films interdits aux moins de 16 / 18 ans
     * (horreur, thrillers, drames…) restent dans l'appli.
     */
    private val porn = Regex(
        "(\\bxxx\\b|porn|hentai|x-rated|\\bfilms? x\\b|\\bx adult|dorcel|brazzers|hustler|playboy|penthouse|redlight|vivid tv|\\berotic|\\berotique|\\bsexe? (tv|channel|hot))",
        RegexOption.IGNORE_CASE,
    )
    /** Catégorie « Adultes » / « For adults » d'un fournisseur IPTV : ce sont des chaînes X. */
    private val adultCategory = Regex("(\\badults?\\b|\\badultes?\\b|for adults|pour adultes)", RegexOption.IGNORE_CASE)
    /** Pas du porno : « Animation adulte » (South Park), films d'horreur / thrillers interdits aux mineurs. */
    private val notPorn = Regex("(anim|cartoon|toon|dessins?|\\bswim\\b|horreur|horror|thriller|epouvante|action|drame|drama|film|cinema|serie|series|-1[268]|interdit)", RegexOption.IGNORE_CASE)

    /** Catégorie pornographique (retirée de l'appli). */
    fun isAdult(categoryName: String): Boolean =
        porn.containsMatchIn(categoryName) || (adultCategory.containsMatchIn(categoryName) && !notPorn.containsMatchIn(categoryName))

    /** Titre ou nom de chaîne pornographique (XXX, porn, Dorcel…). Un « 18+ » seul ne suffit pas. */
    fun isAdultTitle(name: String): Boolean = porn.containsMatchIn(name)

    private val asian = Regex(
        "(?iu)(^|[^\\p{L}])(mangas?|animes?|anim[ée]s? japonais|japon(aise?s?)?|japan(ese)?|jap|asie|asia|asiatiques?|asian|" +
            "cor[ée]e(nne|n)?s?|korea|korean|k-?dramas?|j-?dramas?|c-?dramas?|dramas? asiatiques?|chine|chinois(es?)?|china|chinese|" +
            "ta[iï]wan|thai|tha[iï]lande|crunchyroll|adn|otaku)([^\\p{L}]|$)"
    )

    /** Catégorie de films / séries japonais, coréens, chinois ou d'animes : pas mis en avant (restent dans la recherche). */
    fun isAsian(categoryName: String): Boolean = asian.containsMatchIn(categoryName)

    /**
     * Pays d'origine indiqué par le fournisseur à la fin du nom (« Light Shop (2024) (KR) ») : un titre d'un pays
     * qui n'est ni francophone ni anglophone n'est pas mis en avant (sauf s'il est dans un Top France).
     */
    fun foreignOrigin(name: String): Boolean {
        val code = originCode.findAll(name).lastOrNull()?.groupValues?.get(1) ?: return false
        return code !in notCountry && code !in frEnCountries
    }
    private val originCode = Regex("[(\\[]\\s*([A-Z]{2})\\s*[)\\]]")
    private val frEnCountries = setOf("FR", "BE", "CH", "LU", "MC", "CA", "QC", "US", "GB", "UK", "IE", "AU", "NZ")
    private val notCountry = setOf("HD", "SD", "VF", "VO", "VQ", "ST", "MD", "TS", "TC", "CM", "EN")

    private val prefix = Regex("^[\\s|\\[(#*►-]*([A-Za-z0-9]{2,10})\\s*[|\\])\\-:►•/]")

    fun langOf(categoryName: String): String {
        val up = categoryName.uppercase()
        if (up.contains("VOSTFR")) return "VOSTFR"
        val m = prefix.find(categoryName)
        if (m != null) {
            aliases[m.groupValues[1].uppercase()]?.let { return it }
        }
        // "FR ACTION" (code connu suivi d'un espace)
        val first = up.trim().split(' ', '\t').firstOrNull().orEmpty()
        // « ENGLISH SERIES », « FRENCH MOVIES »…
        if (first.length in 2..10) aliases[first]?.let { if (it != "4K") return it }
        return ""
    }

    private val quebec = Regex("(?iu)\\b(VFQ|QU[EÉ]B[EÉ]C(OIS|OISE)?|QC|CANADA|CANADIEN(NE)?|FR[-_]CA)\\b")
    /** VF québécoise (« VFQ », « QUEBEC », « FR-CA »…) dans un nom de titre ou de catégorie. */
    fun isQuebec(s: String): Boolean = quebec.containsMatchIn(s)

    /** Langue écrite au début du nom d'un titre (« EN - South Park », « FR | … », « [VOSTFR] … »), sinon "". */
    fun langOfName(name: String): String {
        if (name.uppercase().contains("VOSTFR")) return "VOSTFR"
        val m = titlePrefix.find(name) ?: return ""
        return aliases[m.groupValues[1].uppercase()]?.takeIf { it != "4K" } ?: ""
    }

    fun cleanName(categoryName: String): String {
        val m = prefix.find(categoryName)
        val s = if (m != null && aliases.containsKey(m.groupValues[1].uppercase())) categoryName.substring(m.range.last + 1) else categoryName
        return s.trim(' ', '|', '-', ':', '►', '•').ifBlank { categoryName.trim() }
    }

    data class Genre(val id: String, val label: String, val words: List<String>)

    val genres = listOf(
        Genre("action", "Action", listOf("action")),
        Genre("aventure", "Aventure", listOf("aventure", "adventure")),
        Genre("animation", "Animation", listOf("animation", "anime", "manga", "dessin")),
        Genre("comedie", "Comédie", listOf("comedie", "comedy", "humour")),
        Genre("crime", "Policier / Crime", listOf("policier", "crime", "polar", "gangster")),
        Genre("docu", "Documentaire", listOf("documentaire", "documentary", "docu")),
        Genre("drame", "Drame", listOf("drame", "drama")),
        Genre("famille", "Famille / Enfants", listOf("famille", "family", "enfant", "kids", "jeunesse", "disney")),
        Genre("fantastique", "Fantastique", listOf("fantastique", "fantasy", "fantasie")),
        Genre("horreur", "Horreur", listOf("horreur", "horror", "epouvante")),
        Genre("romance", "Romance", listOf("romance", "romantique", "romantic")),
        Genre("scifi", "Science-fiction", listOf("science-fiction", "science fiction", "sci-fi", "scifi", "sf ")),
        Genre("thriller", "Thriller / Suspense", listOf("thriller", "suspense", "mystere", "mystery")),
        Genre("guerre", "Guerre / Histoire", listOf("guerre", "war", "histoire", "history", "historique")),
        Genre("western", "Western", listOf("western")),
        Genre("musique", "Musique", listOf("musique", "music", "concert")),
        Genre("sport", "Sport", listOf("sport")),
        Genre("biopic", "Biopic", listOf("biopic", "biographie", "biography")),
    )

    private val marks = Regex("\\p{Mn}+")

    /** Minuscules sans accents (rapide : appelé sur tout le catalogue). */
    fun normalize(s: String): String {
        var ascii = true
        for (ch in s) if (ch.code > 127) { ascii = false; break }
        if (ascii) return s.lowercase()
        return marks.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase()
    }

    /** Genres reconnus dans un texte (nom de catégorie + champ genre du fournisseur). */
    fun genresOf(text: String): Set<String> {
        if (text.isBlank()) return emptySet()
        val n = " " + normalize(text) + " "
        return genres.filter { g -> g.words.any { n.contains(it) } }.map { it.id }.toSet()
    }

    private val titlePrefix = Regex("^\\s*[\\[(|]?\\s*([A-Za-z0-9]{2,7})\\s*[\\])|:\\-–]+\\s*")
    private val countrySuffix = Regex("\\s*[\\[(]\\s*[A-Z]{2}\\s*[\\])]\\s*$")
    private val yearInTitle = Regex("[\\[(\\s-]((?:19[2-9]|20[0-4])\\d)[\\])\\s]*$")
    private val anyYear = Regex("\\b((?:19[2-9]|20[0-4])\\d)\\b")
    private val qualityTags = Regex(
        "[\\s\\-|\\[(]*\\b(4K|UHD|FHD|HD|SD|HEVC|H265|X265|1080P|720P|MULTI|MULTISUB|VOSTFR|VOST|VFF|VFQ|VF|VO|FRENCH|TRUEFRENCH|SUBFRENCH|DUAL|3D)\\b[\\])]*",
        RegexOption.IGNORE_CASE,
    )

    /** Titre propre : sans préfixe de langue, année, ni étiquettes de qualité. */
    /** Code composé au début du nom (« AR-ANM-S - South Park ») dont le 1er morceau est une langue connue. */
    private val compoundPrefix = Regex("^\\s*([A-Za-z]{2,7})(-[A-Za-z0-9]{1,6})+\\s*[-|:–]\\s+")

    fun cleanTitle(name: String): String {
        var t = name.trim()
        compoundPrefix.find(t)?.let { m -> if (aliases.containsKey(m.groupValues[1].uppercase())) t = t.substring(m.range.last + 1) }
        repeat(2) {
            val m = titlePrefix.find(t)
            if (m != null && aliases.containsKey(m.groupValues[1].uppercase())) t = t.substring(m.range.last + 1)
        }
        // Pays d'origine à la fin (« Earth Abides (2024) (US) ») : retiré avant l'année
        repeat(2) { t = countrySuffix.replace(t, "") }
        t = yearInTitle.replace(t, "")
        t = qualityTags.replace(t, " ")
        t = t.replace(Regex("\\s{2,}"), " ").trim(' ', '-', '|', ':', '.', '_')
        return t.ifBlank { name.trim() }
    }

    fun yearOf(name: String, field: String): Int {
        field.take(4).toIntOrNull()?.takeIf { it in 1920..2049 }?.let { return it }
        return yearInTitle.find(name.trim())?.groupValues?.get(1)?.toIntOrNull()
            ?: anyYear.findAll(name).lastOrNull()?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }

    /** Vrai si le titre n'utilise que l'alphabet latin (exclut arabe, hindi, cyrillique…). */
    fun isLatin(title: String): Boolean {
        for (ch in title) {
            if (!ch.isLetter()) continue
            val c = ch.code
            if (c < 0x0250 || c in 0x1E00..0x1EFF) continue
            return false
        }
        return true
    }

    private val q4k = Regex("\\b(4K|UHD|2160P)\\b", RegexOption.IGNORE_CASE)
    private val qhd = Regex("\\b(FHD|HD|1080P|720P)\\b", RegexOption.IGNORE_CASE)

    /** 2 = 4K, 1 = HD, 0 = inconnu. */
    fun quality(name: String): Int = when { q4k.containsMatchIn(name) -> 2; qhd.containsMatchIn(name) -> 1; else -> 0 }

    /** Libellé court d'une version : « VF 4K », « VOSTFR HD »… */
    fun versionLabel(item: VodItem, category: String? = null): String {
        val l = when (item.lang) { "FR" -> "VF"; "EN" -> "VO"; "" -> ""; else -> langNames[item.lang] ?: item.lang }
        val q = when (quality(item.name)) { 2 -> "4K"; 1 -> "HD"; else -> "" }
        // Langue inconnue : le nom de la catégorie du fournisseur plutôt qu'un numéro
        val base = l.ifEmpty { category?.trim()?.take(20).orEmpty() }
        return listOf(base, q).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { "Version ${item.id}" }
    }
}
