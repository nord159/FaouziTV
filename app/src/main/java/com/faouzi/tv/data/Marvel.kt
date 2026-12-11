package com.faouzi.tv.data

/**
 * Films et séries Marvel (Avengers, X-Men, Spider-Man, séries Netflix / Disney+…) : liste de titres dans
 * `assets/marvel.txt` (français + titre original + année), plus tout titre ou catégorie du fournisseur qui
 * contient « Marvel ». Même reconnaissance par titre que les studios de dessins animés.
 */
class Marvel(text: String) {
    private val list = Studios(text)

    /** [category] : nom de la catégorie du fournisseur (une catégorie « Marvel » compte en entier). */
    fun isMarvel(title: String, year: Int, isSeries: Boolean, category: String?): Boolean {
        if (word.containsMatchIn(title)) return true
        // Catégorie « Marvel » (mais pas « Marvel & DC » : on garde alors seulement les titres reconnus)
        if (category != null && word.containsMatchIn(category) && !dc.containsMatchIn(category)) return true
        // Séries : titres courts sans année (« Loki », « Echo ») acceptés ; films : il faut l'année
        return list.studioOf(title, year, isSeries) != null
    }

    companion object {
        private val dc = Regex("(?i)(^|[^\\p{L}])dc([^\\p{L}]|$)")
        private val word = Regex("(?i)(^|[^\\p{L}])(marvel|mcu)([^\\p{L}]|$)")
    }
}
