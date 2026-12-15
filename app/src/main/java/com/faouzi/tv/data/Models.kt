package com.faouzi.tv.data

enum class ContentType(val key: String) { LIVE("live"), MOVIE("movie"), SERIES("series") }

data class Category(
    val id: String,
    val name: String,
    val type: ContentType,
    val lang: String,
    val cleanName: String,
) {
    val key: String get() = "${type.key}:$id"
}

data class LiveChannel(
    val id: Int,
    val num: Int,
    val name: String,
    val icon: String?,
    val categoryId: String,
    val epgId: String?,
    /** Jours de replay gardés par le fournisseur (tv_archive), 0 = pas de replay. */
    val archiveDays: Int = 0,
) {
    val key: String get() = "live:$id"
}

/** Film ou série (élément affiché en affiche). */
data class VodItem(
    val type: ContentType,
    val id: Int,
    val name: String,
    val image: String?,
    val backdrop: String?,
    val categoryId: String,
    val rating: Double,
    val added: Long,
    val ext: String,
    val genre: String,
    val plot: String,
    val year: String,
    // Calculés au chargement (affichage façon Netflix, tri, recommandations)
    val title: String = name,
    val yearInt: Int = 0,
    val genreIds: Set<String> = emptySet(),
    val latin: Boolean = true,
    val norm: String = "",
    val lang: String = "",
    /** Asiatique / anime, ou pays d'origine ni francophone ni anglophone : mis en avant seulement s'il est dans un Top France. */
    val asian: Boolean = false,
) {
    /** Calculée à la demande (la garder pour chaque titre coûte trop de mémoire sur la Fire TV Stick). */
    val key: String get() = "${type.key}:$id"
}

data class Episode(
    val id: String,
    val season: Int,
    val episodeNum: Int,
    val title: String,
    val ext: String,
    val plot: String,
    val image: String?,
    val durationSecs: Int,
    /** Langue de la version d'où vient l'épisode (saisons réunies de plusieurs versions), "" si inconnue. */
    val lang: String = "",
) {
    val label: String get() = "S${season}É${episodeNum}"
}

data class SeriesInfo(
    val seriesId: Int,
    val plot: String,
    val genre: String,
    val year: String,
    val rating: Double,
    val backdrop: String?,
    val cover: String?,
    val cast: String,
    val episodes: List<Episode>,
    val trailer: String = "",
    val tmdbId: Int = 0,
    /** Titre français (TMDB), vide si inconnu. */
    val frTitle: String = "",
) {
    /** Saisons dans l'ordre, les épisodes spéciaux (saison 0) à la fin. */
    val seasons: List<Int> get() = episodes.map { it.season }.distinct().sortedWith(compareBy({ it == 0 }, { it }))

    fun next(after: Episode): Episode? {
        val ordered = DragonStory.orderedEpisodes(episodes)
        val i = ordered.indexOfFirst { it.id == after.id }
        return if (i >= 0) ordered.getOrNull(i + 1) else null
    }
}

data class MovieInfo(
    val id: Int,
    val plot: String,
    val genre: String,
    val year: String,
    val duration: String,
    val rating: Double,
    val backdrop: String?,
    val cast: String,
    val director: String,
    val trailer: String = "",
    val tmdbId: Int = 0,
    /** Titre français (TMDB), vide si inconnu. */
    val frTitle: String = "",
)

data class EpgEntry(
    val title: String, val description: String, val start: Long, val end: Long,
    /** Heure de début telle que donnée par le fournisseur (« 2026-12-15 20:00:00 », heure du serveur) : sert au replay. */
    val startRaw: String = "",
)

data class Credentials(val server: String, val user: String, val pass: String)
