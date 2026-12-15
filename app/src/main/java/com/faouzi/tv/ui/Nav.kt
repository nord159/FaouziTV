package com.faouzi.tv.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.faouzi.tv.data.ContentType
import com.faouzi.tv.update.UpdateInfo

data class PlayRequest(
    val type: ContentType,          // MOVIE ou SERIES (épisode)
    val itemId: Int,
    val ext: String,
    val startMs: Long = 0,
    val episodeId: String = "",
    val season: Int = 0,
    val episodeNum: Int = 0,
    val episodeTitle: String = "",
)

sealed class Screen {
    val id: Int = nextId++
    val focus = FocusMemory()

    class Loading(val forceRefresh: Boolean) : Screen()
    class Login : Screen()
    class Onboarding : Screen()
    class Main(initialTab: Int) : Screen() {
        var tab by mutableStateOf(initialTab)
        val tabFocus = Array(TAB_COUNT) { FocusMemory() }
    }
    class CategoryGrid(val type: ContentType, val categoryId: String) : Screen()
    class BrowseGrid(val browse: com.faouzi.tv.data.Browse) : Screen()
    class AllCategories(val type: ContentType) : Screen()
    class MovieDetail(val movieId: Int) : Screen()
    class SeriesDetail(val seriesId: Int) : Screen()
    class Player(val request: PlayRequest) : Screen()
    class LiveFull(val group: String) : Screen()
    class Languages(val firstRun: Boolean) : Screen()
    class Genres(val firstRun: Boolean) : Screen()
    class Hidden(val type: ContentType) : Screen()
    /** Ordre des catégories : « live » (groupes du Direct) ou « genres » (rangées des films / séries). */
    class Reorder(val kind: String) : Screen()
    /** Grille des programmes des chaînes d'un groupe du Direct. */
    class Guide(val group: String) : Screen()
    /** Émission en replay (adresse /timeshift/ déjà construite). */
    class Replay(val channel: String, val title: String, val url: String, val durationMs: Long) : Screen()
    class SyncSetup : Screen()
    class TmdbSetup : Screen()
    class SubsSetup : Screen()
    class Cast(val title: String, val names: List<String>) : Screen()

    companion object {
        private var nextId = 1
        const val TAB_HOME = 0
        const val TAB_SERIES = 1
        const val TAB_MOVIES = 2
        // Copie de NORDINE : onglets Enfants (dessins animés par studio) et Mangas
        const val TAB_KIDS = 3
        const val TAB_MANGA = 4
        const val TAB_MYLIST = 5
        const val TAB_LIVE = 6
        const val TAB_SEARCH = 7
        const val TAB_SETTINGS = 8
        /** Ajouté après coup : affiché juste après Mangas dans la barre. */
        const val TAB_FENNECS = 9
        const val TAB_DOCS = 10
        const val TAB_DRAGON = 11
        const val TAB_GAMES = 12
        const val TAB_MARVEL = 13
        const val TAB_ONE_PIECE = 14
        const val TAB_REPLAY = 15
        const val TAB_COUNT = 16
    }
}

class Nav {
    companion object {
        /** Navigation active (pour afficher un message depuis n'importe quel composant). */
        var current: Nav? = null
    }

    val stack = mutableStateListOf<Screen>()
    var update by mutableStateOf<UpdateInfo?>(null)
    var toast by mutableStateOf<String?>(null)

    val top: Screen? get() = stack.lastOrNull()

    fun push(s: Screen) { stack.add(s) }

    fun pop(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        stack.lastOrNull()?.let {
            it.focus.restore = true
            if (it is Screen.Main) it.tabFocus[it.tab].restore = true
        }
        return true
    }

    fun replaceTop(s: Screen) {
        if (stack.isEmpty()) stack.add(s) else stack[stack.lastIndex] = s
    }

    fun reset(vararg screens: Screen) {
        stack.clear(); stack.addAll(screens)
    }
}
