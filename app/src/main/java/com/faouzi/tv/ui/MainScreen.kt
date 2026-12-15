@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.faouzi.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SentimentSatisfied
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.zIndex
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.faouzi.tv.BuildConfig
import com.faouzi.tv.FaouziApp
import com.faouzi.tv.data.ContentType
import com.faouzi.tv.data.LiveChannel
import com.faouzi.tv.data.Progress
import com.faouzi.tv.data.VodItem
import com.faouzi.tv.data.Browse
import com.faouzi.tv.data.HomeBuilder
import com.faouzi.tv.data.HomeData
import com.faouzi.tv.data.HomeRow
import com.faouzi.tv.data.HomeScope
import com.faouzi.tv.data.RowKind
import com.faouzi.tv.data.Tags
import androidx.compose.foundation.lazy.itemsIndexed
import com.faouzi.tv.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MainScreen(s: Screen.Main, nav: Nav) {
    val tabs = listOf("Accueil", "Séries", "Films", "Enfants", "Mangas", "Ma liste", "Direct", "Recherche", "Réglages", "Fennecs", "Docs", "Dragon Ball", "Jeux", "Marvel", "One Piece", "Replay")
    // Raccourcis vers les applis de la TV, dans la barre du haut (OK = ouvrir l'appli, sans changer d'onglet)
    val tabIcons = listOf(
        Icons.Outlined.Home, Icons.Outlined.Tv, Icons.Outlined.Movie, Icons.Outlined.SentimentSatisfied, Icons.Outlined.AutoAwesome,
        Icons.Outlined.FavoriteBorder, Icons.Outlined.LiveTv, Icons.Outlined.Search, Icons.Outlined.Settings, Icons.Outlined.SportsSoccer, Icons.Outlined.Public, Icons.Outlined.AutoAwesome,
        Icons.Outlined.AutoAwesome, Icons.Outlined.Movie, Icons.Outlined.Tv, Icons.Outlined.History,
    )
    val shortcuts = listOf(
        Shortcut(Apps.NETFLIX, "N", Color(0xFFE50914)), Shortcut(Apps.DISNEY, "D+", Color(0xFF113CCF)),
        Shortcut(Apps.YOUTUBE, "▶", Color(0xFFFF0033)), Shortcut(Apps.DEEZER, "♪", Color(0xFFA238FF)),
    )
    val shortcutFrs = remember { List(shortcuts.size) { FocusRequester() } }
    val tabFrs = remember { List(tabs.size) { FocusRequester() } }
    val holder = rememberSaveableStateHolder()
    val context = androidx.compose.ui.platform.LocalContext.current
    // On change d'onglet après un court instant : passer d'un onglet à l'autre reste fluide
    var shownTab by remember { mutableIntStateOf(s.tab) }
    LaunchedEffect(s.tab) { if (shownTab != s.tab) { delay(250); shownTab = s.tab } }

    val parentTab = when (s.tab) {
        Screen.TAB_MARVEL -> Screen.TAB_MOVIES
        Screen.TAB_DRAGON, Screen.TAB_ONE_PIECE -> Screen.TAB_SERIES
        else -> s.tab
    }
    val topTabs = listOf(Screen.TAB_HOME, Screen.TAB_SERIES, Screen.TAB_MOVIES, Screen.TAB_KIDS, Screen.TAB_MANGA,
        Screen.TAB_FENNECS, Screen.TAB_DOCS, Screen.TAB_MYLIST, Screen.TAB_GAMES, Screen.TAB_LIVE, Screen.TAB_REPLAY)

    // Retour : depuis le contenu on remonte aux onglets ; depuis les onglets on demande « Quitter ? »
    var tabBarFocused by remember { mutableStateOf(false) }
    var askQuit by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = !askQuit) {
        if (tabBarFocused) askQuit = true
        else try { tabFrs[parentTab].requestFocus() } catch (_: Exception) { askQuit = true }
    }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        // Barre du haut « grandes icônes » : logo, onglets, vrais logos des applis, Recherche et Réglages,
        // répartis sur toute la largeur (défilement seulement si l'écran est trop étroit)
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 2.dp)) {
            val fits = maxWidth - 100.dp >= 54.dp * (topTabs.size + 2 + shortcuts.size)
            Row(
                Modifier.fillMaxWidth().then(if (fits) Modifier else Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState())),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Logo(17)
                    Clock()
                }
                Spacer(Modifier.width(10.dp))
                Row(
                    // On n'entre dans les onglets que par ↑ (ou Retour) : au bout d'une rangée, → ou ← ne saute plus
                    // sur un onglet (ce qui changeait d'onglet sans le vouloir)
                    Modifier.then(if (fits) Modifier.weight(1f) else Modifier).focusProperties {
                        enter = { dir -> if (dir == FocusDirection.Left || dir == FocusDirection.Right) FocusRequester.Cancel else tabFrs[parentTab] }
                    }.focusGroup().onFocusChanged { tabBarFocused = it.hasFocus },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (fits) Arrangement.SpaceEvenly else Arrangement.spacedBy(4.dp),
                ) {
                    val cell = Modifier.widthIn(min = 54.dp)
                    @Composable fun tab(i: Int) = TabItem(tabs[i], tabIcons[i], parentTab == i, cell.focusRequester(tabFrs[i]).onFocusChanged {
                        if (it.isFocused) {
                            // Le focus reste sur les onglets : le contenu ne le « vole » pas
                            if (s.tabFocus[i].key == null) s.tabFocus[i].key = "__tabbar"
                            if (s.tab != i) s.tab = i
                        }
                    })
                    // Fennecs juste après Mangas
                    for (i in topTabs) tab(i)
                    BarSeparator()
                    // Netflix, Disney+, YouTube (SmartTube) et Deezer : OK = ouvrir l'appli, sans changer d'onglet
                    shortcuts.forEachIndexed { j, sc ->
                        AppItem(sc, cell.focusRequester(shortcutFrs[j])) { Apps.open(context, sc.app, nav) }
                    }
                    BarSeparator()
                    tab(Screen.TAB_SEARCH)
                    tab(Screen.TAB_SETTINGS)
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            key(shownTab) {
                holder.SaveableStateProvider("tab$shownTab") {
                    val mem = s.tabFocus[shownTab]
                    when (shownTab) {
                        Screen.TAB_HOME -> NetflixHome(HomeScope.ALL, nav, mem)
                        Screen.TAB_SERIES -> NetflixHome(HomeScope.SERIES, nav, mem)
                        Screen.TAB_MOVIES -> NetflixHome(HomeScope.MOVIES, nav, mem)
                        Screen.TAB_MYLIST -> BrowseGrid(Browse("Ma liste", HomeScope.ALL, special = "mylist"), nav, mem, showTitle = false)
                        Screen.TAB_LIVE -> LiveTab(nav, mem)
                        Screen.TAB_SEARCH -> SearchTab(nav, mem)
                        Screen.TAB_KIDS -> NetflixHome(HomeScope.KIDS, nav, mem)
                        Screen.TAB_MANGA -> NetflixHome(HomeScope.MANGA, nav, mem)
                        Screen.TAB_FENNECS -> FennecsTab(nav, mem)
                        Screen.TAB_DOCS -> NetflixHome(HomeScope.DOCS, nav, mem)
                        Screen.TAB_DRAGON -> BrowseGrid(Browse("Dragon Ball · L’histoire", HomeScope.SERIES, special = "dragon-ball"), nav, mem, showTitle = true)
                        Screen.TAB_GAMES -> GamesTab(nav, mem)
                        Screen.TAB_MARVEL -> BrowseGrid(Browse("Marvel · Films", HomeScope.MOVIES, special = "marvel"), nav, mem, showTitle = true)
                        Screen.TAB_ONE_PIECE -> BrowseGrid(Browse("One Piece · Séries", HomeScope.SERIES, special = "one-piece"), nav, mem, showTitle = true)
                        Screen.TAB_REPLAY -> ReplayTab(nav, mem)
                        else -> SettingsTab(nav, mem)
                    }
                }
            }
        }
    }
    if (askQuit) QuitDialog(onQuit = {
        FaouziApp.instance.live.stop()
        (context as? android.app.Activity)?.finish()
    }, onCancel = {
        askQuit = false
        try { tabFrs[parentTab].requestFocus() } catch (_: Exception) { }
    })
    }
}

/** « Quitter FaouziTV ? » (Retour depuis la barre d'onglets). */
@Composable
private fun QuitDialog(onQuit: () -> Unit, onCancel: () -> Unit) {
    val fr = remember { FocusRequester() }
    androidx.activity.compose.BackHandler { onCancel() }
    Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(420.dp).clip(RoundedCornerShape(12.dp)).background(C.surface).padding(28.dp).focusTrap(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Quitter FaouziTV ?", color = C.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton("Quitter", onQuit, Modifier.focusRequester(fr), primary = true)
                TvButton("Annuler", onCancel)
            }
        }
    }
    LaunchedEffect(Unit) { delay(80); try { fr.requestFocus() } catch (_: Exception) { } }
}

/** Matchs et grands événements sportifs d'aujourd'hui sur les chaînes sport (rien si aucun). */
@Composable
private fun SportTodayRow(nav: Nav, mem: FocusMemory) {
    val app = FaouziApp.instance
    var list by remember { mutableStateOf(emptyList<Pair<LiveChannel, com.faouzi.tv.data.EpgEntry>>()) }
    LaunchedEffect(app.catalog.version) {
        list = try { app.catalog.sportToday() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { emptyList() }
    }
    if (list.isEmpty()) return
    val fmt = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.FRANCE) }
    Column {
        RowTitle("⚽ Sport du jour")
        LazyRow(contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list, key = { "${it.first.id}:${it.second.start}" }) { (ch, e) ->
                val now = System.currentTimeMillis()
                val whenTxt = if (e.start <= now) "En ce moment" else "À " + fmt.format(java.util.Date(e.start))
                TextTile(e.title, "${ch.name.take(22)} · $whenTxt", {
                    app.live.play(ch)
                    nav.push(Screen.LiveFull(ch.categoryId))
                }, Modifier.remembered(mem, "sport/${ch.id}/${e.start}"))
            }
        }
    }
}

/** Heure (et jour) sous le logo, mise à jour chaque minute. */
@Composable
private fun Clock() {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000L - now % 60_000L + 200)
        }
    }
    val txt = remember(now) { java.text.SimpleDateFormat("EEE d · HH:mm", java.util.Locale.FRANCE).format(java.util.Date(now)) }
    Text(txt, color = C.dim, fontSize = 12.sp, maxLines = 1)
}

private class Shortcut(val app: Apps.App, val initial: String, val color: Color)

@Composable
private fun BarSeparator() {
    Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(48.dp).background(Color(0xFF3A3A46)))
}

/** Case de la barre du haut : visuel au-dessus, nom dessous ; focus = fond sombre, cadre orange, un peu plus grande. */
@Composable
private fun BarItem(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit, visual: @Composable (Boolean) -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(if (focused) 1.1f else 1f, label = "scale")
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier.zIndex(if (focused) 1f else 0f)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(if (focused) Color(0xFF1F1F29) else Color.Transparent)
            .border(2.dp, if (focused) C.accent else Color.Transparent, shape)
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.height(30.dp), contentAlignment = Alignment.Center) { visual(focused) }
        Spacer(Modifier.height(3.dp))
        Text(
            label, fontSize = 12.5.sp, maxLines = 1, softWrap = false,
            color = if (focused || selected) C.text else C.dim,
            fontWeight = if (focused || selected) FontWeight.Bold else FontWeight.Medium,
        )
        Box(Modifier.padding(top = 2.dp).width(18.dp).height(2.dp).background(if (selected && !focused) C.accent else Color.Transparent))
    }
}

@Composable
private fun TabItem(label: String, icon: ImageVector, selected: Boolean, modifier: Modifier) {
    BarItem(label, selected, modifier, onClick = {}) { focused ->
        Icon(icon, null, Modifier.size(29.dp), tint = if (focused) C.accent else if (selected) C.text else C.dim)
    }
}

/** Raccourci vers une appli : son vrai logo (lu sur la TV), sinon une vignette de couleur avec son initiale. */
@Composable
private fun AppItem(sc: Shortcut, modifier: Modifier, onClick: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val logo by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, sc.app) {
        value = withContext(Dispatchers.IO) { Apps.logo(context, sc.app)?.asImageBitmap() }
    }
    BarItem(sc.app.name, false, modifier, onClick) {
        Box(
            Modifier.width(50.dp).height(30.dp).clip(RoundedCornerShape(7.dp)).background(if (logo != null) Color.Black else sc.color),
            contentAlignment = Alignment.Center,
        ) {
            val l = logo
            if (l != null) Image(l, sc.app.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            else Text(sc.initial, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black)
        }
    }
}

/** Accueil façon Netflix (Accueil, Séries, Films, Enfants). */
@Composable
fun NetflixHome(scope: HomeScope, nav: Nav, mem: FocusMemory) {
    val app = FaouziApp.instance
    val ver = app.catalog.version
    val rev = app.store.revision
    var error by remember { mutableStateOf<String?>(null) }
    val charts = com.faouzi.tv.data.TopCharts.version
    // Dernier accueil connu de cet onglet affiché tout de suite (pas d'écran « Préparation… » à chaque retour),
    // puis remplacé seulement si quelque chose a changé.
    val disk = app.home.diskVersion
    val data by produceState(app.home.cached(scope), ver, rev, scope, charts, disk) {
        // Avant la fin du chargement : l'accueil enregistré au dernier lancement
        if (!app.catalog.vodReady) { app.home.cached(scope)?.let { value = it }; return@produceState }
        val stamp = app.home.stamp()
        value = try {
            withContext(Dispatchers.Default) { app.home.build(scope, stamp) }.also { error = null }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e // onglet quitté ou accueil recalculé : ce n'est pas une erreur, on ne vide pas l'accueil
        } catch (e: Exception) {
            error = "${e.javaClass.simpleName}: ${e.message}"; HomeData(emptyList(), emptyList())
        }
        // Puis on prépare les autres onglets (Accueil / Films / Séries) en avance : ils s'ouvrent ensuite d'un coup
        delay(1500)
        app.home.prewarm()
    }
    // L'élément sélectionné passe par ici sans redessiner tout l'écran à chaque appui sur la télécommande :
    // seule la bannière l'écoute.
    // Chaque sélection est un nouvel événement (même si on revient sur la même affiche) : la bannière ne
    // peut plus rester bloquée sur un ancien titre.
    val focusFlow = remember { kotlinx.coroutines.flow.MutableStateFlow<Pair<VodItem, Int>?>(null) }
    val moves = remember { intArrayOf(0) }
    val onFocused: (VodItem) -> Unit = remember { { v: VodItem -> focusFlow.value = v to ++moves[0] } }
    val open: (VodItem) -> Unit = remember(nav) { { v: VodItem -> openItem(v, nav) } }
    val notYet: () -> Boolean = { (!app.catalog.vodReady).also { if (it) nav.toast = "Films et séries encore en chargement, quelques secondes…" } }
    val d = data
    val firstRow = d?.rows?.firstOrNull { it.items.isNotEmpty() }?.id

    Column(Modifier.fillMaxSize()) {
        HomeBanner(d?.banner ?: emptyList(), focusFlow)
        val err = app.catalog.vodError ?: error
        when {
            err != null -> Text("Erreur de chargement : $err\nEssaie Réglages › Rafraîchir la liste.", color = C.text, modifier = Modifier.padding(48.dp))
            !app.catalog.vodReady && d == null -> Text("Chargement des films et séries…", color = C.dim, modifier = Modifier.padding(48.dp))
            d == null -> Text("Préparation…", color = C.dim, modifier = Modifier.padding(48.dp))
            d.rows.all { it.items.isEmpty() } && scope != HomeScope.ALL ->
                Text("Rien à afficher ici pour l'instant.", color = C.dim, modifier = Modifier.padding(48.dp))
        }
        if (d != null) FadedRows(Modifier.weight(1f)) { rowSpec -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
            // « Sport du jour » sur l'Accueil, juste après la première rangée (Continuer à regarder)
            val split = if (scope == HomeScope.ALL) 1 else d.rows.size
            itemsIndexed(d.rows, key = { _, r -> r.id }) { index, row -> androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides rowSpec) {
                Column {
                if (index == split) SportTodayRow(nav, mem)
                when (row.kind) {
                    RowKind.BROWSE -> LanguageRow(d.langs, scope, nav, mem)
                    RowKind.TOP10 -> Top10Row(row, mem, { if (!notYet()) open(it) }, onFocused)
                    else -> PosterRow(
                        row.title, row.items, row.id, mem,
                        onClick = { item -> if (!notYet()) row.progress[item.key]?.let { resume(item, it, nav) } ?: open(item) },
                        onFocused = onFocused,
                        progressOf = { row.progress[it.key]?.fraction ?: app.store.progressOf(it.key)?.fraction },
                        subtitleOf = { item ->
                            row.progress[item.key]?.takeIf { item.type == ContentType.SERIES }?.let { "S${it.season}É${it.episodeNum} · ${item.title}" }
                                ?: if (row.id == "newep") "Nouvel épisode" else null
                        },
                        initialFocus = row.id == firstRow,
                        onMenu = when {
                            row.kind == RowKind.CONTINUE -> { item ->
                                removeEverywhere(item)
                                nav.toast = "${item.title} retiré de « Continuer à regarder »"
                            }
                            row.id == "mylist" -> { item -> toggleMyList(item) }
                            else -> null
                        },
                        trailing = row.seeAll?.let { b -> { MoreTile({ if (!notYet()) nav.push(Screen.BrowseGrid(b)) }, Modifier.remembered(mem, "${row.id}/more")) } },
                    )
                }
                }
            } }
            if (scope == HomeScope.ALL && d.rows.size <= 1) item(key = "sport") { SportTodayRow(nav, mem) }
        } }
    }
}

/**
 * Bannière du haut. Elle suit la sélection seulement quand on s'arrête un instant sur une affiche :
 * en faisant défiler vite, on ne charge plus une grande image (et le résumé) à chaque appui.
 */
@Composable
private fun HomeBanner(banner: List<VodItem>, focusFlow: kotlinx.coroutines.flow.StateFlow<Pair<VodItem, Int>?>) {
    val app = FaouziApp.instance
    // La bannière montre l'affiche sélectionnée ; tant qu'aucune ne l'est (focus sur les onglets),
    // elle fait défiler les titres mis en avant. C'est un état Compose : chaque sélection la redessine.
    var focused by remember { mutableStateOf<VodItem?>(null) }
    LaunchedEffect(focusFlow) {
        focusFlow.collectLatest { ev ->
            val item = ev?.first ?: return@collectLatest
            if (focused != null) delay(350)
            focused = item
        }
    }
    var rot by remember { mutableIntStateOf(0) }
    LaunchedEffect(banner, focused == null) { while (focused == null && banner.size > 1) { delay(8000); rot++ } }
    val shown = focused ?: banner.getOrNull(if (banner.isEmpty()) 0 else rot % banner.size)

    // L'image large et le résumé sont chargés un court instant après la sélection
    var backdrop by remember { mutableStateOf<String?>(null) }
    var plot by remember { mutableStateOf("") }
    var meta by remember { mutableStateOf("") }
    var frTitle by remember { mutableStateOf("") }
    LaunchedEffect(shown?.key) {
        val it = shown ?: return@LaunchedEffect
        backdrop = it.backdrop; plot = it.plot; meta = metaOf(it); frTitle = ""
        if (it.type == ContentType.MOVIE) {
            val cached = app.catalog.cachedMovieInfo(it.id)
            val i = cached ?: run { delay(300); app.catalog.movieInfo(it.id) }
            if (i != null) { backdrop = i.backdrop; plot = i.plot; meta = metaOf(it, i.year, i.genre); frTitle = i.frTitle }
        } else {
            // Le résumé n'est plus gardé dans la liste (mémoire) : on le demande pour la série affichée
            val cached = app.catalog.cachedSeriesInfo(it.id)
            val i = cached ?: run { delay(300); app.catalog.seriesInfo(it.id) }
            if (i != null) { backdrop = i.backdrop ?: backdrop; plot = i.plot; meta = metaOf(it, i.year, i.genre); frTitle = i.frTitle }
        }
    }
    Banner(shown, backdrop, plot, meta, Modifier.height(186.dp), title = frTitle)
}

@Composable
private fun Top10Row(row: HomeRow, mem: FocusMemory, open: (VodItem) -> Unit, onFocused: (VodItem) -> Unit) {
    Column {
        RowTitle(row.title)
        LazyRow(contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(row.items, key = { _, it -> it.key }) { i, item ->
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        "${i + 1}", color = Color(0xFF2A2A33), fontSize = 92.sp, fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(end = 2.dp),
                    )
                    PosterCard(item, { open(item) }, Modifier.remembered(mem, "top10/${item.key}"), onFocused = { onFocused(item) })
                }
            }
        }
    }
}

/** « Parcourir par langue » : tout le catalogue reste accessible, sans les noms de listes du fournisseur. */
@Composable
private fun LanguageRow(langs: List<Pair<String, Int>>, scope: HomeScope, nav: Nav, mem: FocusMemory) {
    if (langs.isEmpty()) return
    Column {
        RowTitle("Parcourir par langue")
        LazyRow(contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(langs, key = { it.first }) { (code, count) ->
                val label = Tags.langNames[code] ?: code
                TextTile(label, titres(count), { nav.push(Screen.BrowseGrid(Browse(label, scope, special = "lang:$code"))) }, Modifier.remembered(mem, "lang/$code"))
            }
        }
    }
}

fun openItem(item: VodItem, nav: Nav) {
    if (item.type == ContentType.MOVIE) nav.push(Screen.MovieDetail(item.id)) else nav.push(Screen.SeriesDetail(item.id))
}

/** Reprise directe depuis « Continuer à regarder ». */
fun resume(item: VodItem, p: Progress, nav: Nav) {
    if (item.type == ContentType.MOVIE) {
        nav.push(Screen.Player(PlayRequest(ContentType.MOVIE, item.id, item.ext, p.position)))
    } else {
        nav.push(Screen.Player(PlayRequest(ContentType.SERIES, item.id, p.ext, p.position, p.episodeId, p.season, p.episodeNum)))
    }
}

@Composable
fun ChannelTile(ch: LiveChannel, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    Column(
        modifier.width(150.dp).clip(RoundedCornerShape(8.dp))
            .background(if (focused) C.focus else C.surface)
            .clickable(interactionSource = src, indication = null, onClick = onClick).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(120.dp, 60.dp), contentAlignment = Alignment.Center) {
            if (ch.icon != null) AsyncImage(ch.icon, ch.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            else Text(ch.name.take(12), color = if (focused) Color.Black else C.dim, fontSize = 12.sp)
        }
        Text(ch.name, color = if (focused) Color.Black else C.text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
fun SearchTab(nav: Nav, mem: FocusMemory) {
    val app = FaouziApp.instance
    var q by rememberSaveable { mutableStateOf("") }
    var res by remember { mutableStateOf(Triple(emptyList<LiveChannel>(), emptyList<VodItem>(), emptyList<VodItem>())) }
    val ver = app.catalog.version
    LaunchedEffect(q, ver) {
        delay(350)
        res = withContext(Dispatchers.Default) { app.catalog.search(q) }
    }
    // Programme TV : émissions en cours / à venir qui correspondent (un peu plus lent : guide de chaque chaîne)
    var tv by remember { mutableStateOf(emptyList<Pair<LiveChannel, com.faouzi.tv.data.EpgEntry>>()) }
    LaunchedEffect(q) {
        tv = emptyList()
        delay(600)
        tv = try { app.catalog.searchTv(q) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { emptyList() }
    }
    val colors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = C.text, unfocusedTextColor = C.text, focusedBorderColor = C.accent, unfocusedBorderColor = C.dim,
        focusedLabelColor = C.accent, unfocusedLabelColor = C.dim, cursorColor = C.accent,
    )
    // « Suivant » / « Rechercher » / « OK » du clavier Fire TV : on lance la recherche tout de suite,
    // on ferme le clavier et on descend sur les résultats
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val validate: () -> Unit = {
        keyboard?.hide()
        scope.launch {
            if (q.trim().length >= 2) {
                res = withContext(Dispatchers.Default) { app.catalog.search(q) }
                app.store.addRecentSearch(q)
            }
            delay(150)
            focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Down)
        }
    }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            q, { q = it }, label = { Text("Rechercher une chaîne, un film, une série…") }, singleLine = true, colors = colors,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                onSearch = { validate() }, onNext = { validate() }, onDone = { validate() }, onGo = { validate() },
            ),
            modifier = Modifier.padding(horizontal = 48.dp, vertical = 8.dp).width(560.dp).remembered(mem, "field", initial = true),
        )
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 40.dp)) {
            // Films / séries pas encore prêts (ou en erreur) : on le dit au lieu de n'afficher aucun résultat
            val vodErr = app.catalog.vodError
            if (vodErr != null) item(key = "vodErr") {
                Text("Films et séries non chargés : $vodErr\nEssaie Réglages › Rafraîchir la liste.", color = C.text, modifier = Modifier.padding(horizontal = 48.dp, vertical = 8.dp))
            } else if (!app.catalog.vodReady) item(key = "vodWait") {
                Text("Films et séries encore en chargement, les résultats arrivent dans quelques secondes…", color = C.dim, modifier = Modifier.padding(horizontal = 48.dp, vertical = 8.dp))
            }
            if (res.first.isNotEmpty()) item(key = "ch") {
                Column {
                    RowTitle("Chaînes TV (${res.first.size})")
                    LazyRow(contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(res.first.distinctBy { it.key }, key = { it.key }) { ch ->
                            ChannelTile(ch, {
                                app.store.addRecentSearch(q)
                                app.live.play(ch)
                                nav.push(Screen.LiveFull(ch.categoryId))
                            }, Modifier.remembered(mem, "s/${ch.key}"))
                        }
                    }
                }
            }
            if (tv.isNotEmpty()) item(key = "tv") {
                Column {
                    RowTitle("À la TV (${tv.size})")
                    val fmt = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.FRANCE) }
                    LazyRow(contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(tv, key = { "${it.first.id}:${it.second.start}" }) { (ch, e) ->
                            val now = System.currentTimeMillis()
                            val whenTxt = if (e.start <= now) "En ce moment" else "À " + fmt.format(java.util.Date(e.start))
                            TextTile(e.title, "${ch.name.take(22)} · $whenTxt", {
                                app.store.addRecentSearch(q)
                                app.live.play(ch)
                                nav.push(Screen.LiveFull(ch.categoryId))
                            }, Modifier.remembered(mem, "tv/${ch.id}/${e.start}"))
                        }
                    }
                }
            }
            if (q.trim().length < 2) {
                if (app.catalog.vodReady) item(key = "surprise") {
                    TvButton("🎲  Surprends-moi : un film au hasard", {
                        val pick = app.catalog.surprise()
                        if (pick != null) openItem(pick, nav) else nav.toast = "Pas de film à proposer pour le moment"
                    }, Modifier.padding(horizontal = 48.dp, vertical = 8.dp).remembered(mem, "surprise"), primary = true)
                }
                val recent = app.store.recentSearches
                if (recent.isNotEmpty()) item(key = "recent") {
                    Column {
                        RowTitle("Recherches récentes")
                        LazyRow(contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(recent, key = { it }) { r ->
                                TextTile(r, null, { q = r }, Modifier.remembered(mem, "r/$r"))
                            }
                        }
                    }
                }
            }
            // Sous l'affiche sélectionnée : la catégorie du fournisseur, pour distinguer VF / VO d'un même titre
            val src: (VodItem) -> String? = { v -> app.catalog.categoryOf(v)?.name?.let { "${v.title} · ${it.take(28)}" } }
            item(key = "mv") { PosterRow("Films (${res.second.size})", res.second, "smv", mem, { app.store.addRecentSearch(q); openItem(it, nav) }, {}, subtitleOf = src) }
            item(key = "se") { PosterRow("Séries (${res.third.size})", res.third, "sse", mem, { app.store.addRecentSearch(q); openItem(it, nav) }, {}, subtitleOf = src) }
            if (q.length >= 2 && res.first.isEmpty() && res.second.isEmpty() && res.third.isEmpty() && tv.isEmpty()) item {
                Text("Aucun résultat pour « $q ».", color = C.dim, modifier = Modifier.padding(48.dp))
            }
        }
    }
}

@Composable
fun SettingsTab(nav: Nav, mem: FocusMemory) {
    var remoteContext: android.content.Context = androidx.compose.ui.platform.LocalContext.current
    while (remoteContext is android.content.ContextWrapper && remoteContext !is MainActivity) {
        val next = remoteContext.baseContext
        if (next === remoteContext) break
        remoteContext = next
    }
    val remoteActivity = remoteContext as? MainActivity
    val app = FaouziApp.instance
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    @Suppress("UNUSED_VARIABLE") val rev = app.store.revision
    var refreshing by remember { mutableStateOf<String?>(null) }
    val creds = app.store.credentials
    val fmtLabel = when (app.store.streamFormat) {
        "ts" -> "TS uniquement"
        "hls" -> "HLS uniquement"
        else -> if (app.store.stableLive) "Auto (HLS puis TS)" else "Auto (TS puis HLS)"
    }

    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 48.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            SettingRow("Rafraîchir la liste", refreshing ?: "Recharger chaînes, films et séries depuis le fournisseur", Modifier.remembered(mem, "refresh", initial = true)) {
                if (refreshing != null) return@SettingRow
                refreshing = "Démarrage…"
                scope.launch {
                    try {
                        app.catalog.refresh { refreshing = it }
                        nav.toast = "Liste à jour ✓"
                    } catch (e: Exception) {
                        nav.toast = "Échec : ${e.message}"
                    }
                    refreshing = null
                }
            }
        }
        if (remoteActivity != null) item {
            SettingRow("Télécommande VODTV", "Associer ou arrêter la télécommande Wi-Fi", Modifier.remembered(mem, "vod-remote")) {
                remoteActivity.showVodRemote()
            }
        }
        item {
            SettingRow("Format du flux TV", fmtLabel, Modifier.remembered(mem, "format")) {
                app.store.streamFormat = when (app.store.streamFormat) { "auto" -> "ts"; "ts" -> "hls"; else -> "auto" }
            }
        }
        item {
            val stableHint = when {
                !app.store.stableLive -> "Désactivé : démarrage rapide"
                app.store.streamFormat == "ts" -> "Indisponible en TS uniquement ; choisir Auto ou HLS"
                else -> "Objectif : 1 min 30 de retard si la chaîne le permet"
            }
            SettingRow("Direct stabilisé (–1 min 30)", stableHint, Modifier.remembered(mem, "stable-live")) {
                app.store.stableLive = !app.store.stableLive
                nav.toast = "Le réglage s’applique à la prochaine chaîne"
            }
        }
        item { SettingRow("Langues de l'accueil", app.store.languages.joinToString(", ") { it.ifEmpty { "sans langue" } }, Modifier.remembered(mem, "langs")) { nav.push(Screen.Languages(false)) } }
        item { SettingRow("Genres préférés", "${app.store.genres.size} genre(s) choisi(s)", Modifier.remembered(mem, "genres")) { nav.push(Screen.Genres(false)) } }
        item { SettingRow("Ordre des catégories du Direct", "Favoris, Sport, Info… dans l'ordre que tu veux", Modifier.remembered(mem, "ordl")) { nav.push(Screen.Reorder("live")) } }
        item { SettingRow("Ordre des genres (films et séries)", "Action, Comédies, Policiers… dans l'ordre que tu veux", Modifier.remembered(mem, "ordg")) { nav.push(Screen.Reorder("genres")) } }
        item { SettingRow("Masquer des catégories TV", "", Modifier.remembered(mem, "hl")) { nav.push(Screen.Hidden(ContentType.LIVE)) } }
        item { SettingRow("Masquer des catégories films", "", Modifier.remembered(mem, "hm")) { nav.push(Screen.Hidden(ContentType.MOVIE)) } }
        item { SettingRow("Masquer des catégories séries", "", Modifier.remembered(mem, "hs")) { nav.push(Screen.Hidden(ContentType.SERIES)) } }
        item {
            val sub = if (app.store.syncToken.isBlank()) "Désactivée : Ma liste et la reprise restent sur cette Fire TV"
                else com.faouzi.tv.data.Sync.status.ifEmpty { "Activée" + if (app.store.lastSync > 0) " · dernière synchro à " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.FRANCE).format(java.util.Date(app.store.lastSync)) else "" }
            SettingRow("Synchronisation entre Fire TV", sub, Modifier.remembered(mem, "sync")) { nav.push(Screen.SyncSetup()) }
        }
        item {
            SettingRow("Titres et résumés en français (TMDB)", if (app.store.tmdbKey.isBlank()) "Désactivé" else "Activé", Modifier.remembered(mem, "tmdb")) { nav.push(Screen.TmdbSetup()) }
        }
        item {
            SettingRow("Sous-titres français pour la VO (OpenSubtitles)", if (app.store.subsReady) "Activé" else "Désactivé", Modifier.remembered(mem, "subs")) { nav.push(Screen.SubsSetup()) }
        }
        item {
            SettingRow("Vérifier les mises à jour", "Version actuelle : ${BuildConfig.VERSION_NAME}", Modifier.remembered(mem, "upd")) {
                scope.launch {
                    val u = Updater.check()
                    if (u != null) nav.update = u else nav.toast = "Tu as déjà la dernière version ✓"
                }
            }
        }
        item {
            val ext = remember { Apps.externalPlayer(context)?.second }
            SettingRow(
                "Lecteur de secours du Direct",
                (if (app.store.autoExternalPlayer) "Activé" else "Désactivé") + " · " +
                    (ext?.let { "$it installé" } ?: "installe VLC depuis l'Appstore Amazon"),
                Modifier.remembered(mem, "extPlayer"),
            ) { app.store.autoExternalPlayer = !app.store.autoExternalPlayer }
        }
        item {
            SettingRow("Format de l'image", com.faouzi.tv.util.VideoFormat.label(app.store.videoFormat), Modifier.remembered(mem, "videoFormat")) {
                app.store.videoFormat = com.faouzi.tv.util.VideoFormat.next(app.store.videoFormat)
            }
        }
        item {
            val sub = when (app.store.subtitleScale) { 0.8f -> "Petit"; 1.3f -> "Grand"; else -> "Moyen" }
            SettingRow("Taille des sous-titres", sub, Modifier.remembered(mem, "subs")) {
                app.store.subtitleScale = when (app.store.subtitleScale) { 0.8f -> 1f; 1f -> 1.3f; else -> 0.8f }
            }
        }
        item {
            SettingRow("Taille du texte", if (app.store.uiScale > 1f) "Grand" else "Normal", Modifier.remembered(mem, "ui")) {
                app.store.uiScale = if (app.store.uiScale > 1f) 1f else 1.15f
            }
        }
        item {
            SettingRow("Nom du profil", "« Continuer à regarder pour ${app.store.profileName} »", Modifier.remembered(mem, "profile")) {
                nav.toast = "Les profils arrivent dans la prochaine version"
            }
        }
        item {
            var speed by remember { mutableStateOf<String?>(null) }
            SettingRow("Tester ma connexion", speed ?: "Mesure le débit vers ton fournisseur TV (8 secondes)", Modifier.remembered(mem, "speed")) {
                if (speed == "Test en cours…") return@SettingRow
                speed = "Test en cours…"
                // Un abonnement = souvent une seule connexion à la fois : on coupe le Direct pendant le test
                app.live.stop()
                scope.launch {
                    val r = com.faouzi.tv.data.SpeedTest.run(app.catalog, app.store)
                    speed = if (r == null) "Test impossible : fournisseur injoignable" else
                        String.format(java.util.Locale.FRANCE, "%.1f Mbit/s · réponse en %d ms · %s", r.mbps, r.firstByteMs,
                            com.faouzi.tv.data.SpeedTest.verdict(r.mbps))
                }
            }
        }
        item {
            // Minutes restantes mises à jour toutes les 30 s
            var tick by remember { mutableIntStateOf(0) }
            LaunchedEffect(Unit) { while (true) { delay(30_000); tick++ } }
            val label = remember(tick, SleepTimer.endAt) { SleepTimer.label() }
            SettingRow("Minuterie de mise en veille", label, Modifier.remembered(mem, "sleep")) { SleepTimer.next() }
        }
        item {
            var confirm by remember { mutableStateOf(false) }
            SettingRow(if (confirm) "Confirmer : effacer l'historique ?" else "Effacer l'historique de visionnage",
                "Positions, titres vus et goûts appris (Ma liste est gardée)", Modifier.remembered(mem, "clear")) {
                if (confirm) { app.store.clearHistory(); confirm = false; nav.toast = "Historique effacé" } else confirm = true
            }
        }
        item {
            val exp = app.store.expiry
            val expTxt = if (exp > 0) " · expire le " + java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.FRANCE).format(java.util.Date(exp * 1000)) else ""
            SettingRow("Changer de compte", (creds?.let { "${it.server} · ${it.user}" } ?: "") + expTxt, Modifier.remembered(mem, "account")) {
                app.live.stop()
                nav.reset(Screen.Login())
            }
        }
    }
}

@Composable
private fun SettingRow(title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    Column(
        modifier.width(640.dp).clip(RoundedCornerShape(8.dp)).background(if (focused) C.focus else C.surface)
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
    ) {
        Text(title, color = if (focused) Color.Black else C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        if (sub.isNotEmpty()) Text(sub, color = if (focused) Color.DarkGray else C.dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
