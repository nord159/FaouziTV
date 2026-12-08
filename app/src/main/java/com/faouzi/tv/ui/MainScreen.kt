@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.faouzi.tv.ui

import androidx.compose.foundation.background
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
    val tabs = listOf("Accueil", "Séries", "Films", "Enfants", "Mangas", "Ma liste", "Direct", "Recherche", "Réglages")
    // Raccourcis vers les applis de la TV, dans la barre du haut (OK = ouvrir l'appli, sans changer d'onglet)
    val shortcuts = listOf(Apps.NETFLIX to Color(0xFFE50914), Apps.DISNEY to Color(0xFF113CCF), Apps.YOUTUBE to Color(0xFFFF0000), Apps.DEEZER to Color(0xFFA238FF))
    val shortcutFrs = remember { List(shortcuts.size) { FocusRequester() } }
    val tabFrs = remember { List(tabs.size) { FocusRequester() } }
    val holder = rememberSaveableStateHolder()
    val context = androidx.compose.ui.platform.LocalContext.current
    // On change d'onglet après un court instant : passer d'un onglet à l'autre reste fluide
    var shownTab by remember { mutableIntStateOf(s.tab) }
    LaunchedEffect(s.tab) { if (shownTab != s.tab) { delay(250); shownTab = s.tab } }

    // Retour : depuis le contenu on remonte aux onglets ; depuis les onglets on demande « Quitter ? »
    var tabBarFocused by remember { mutableStateOf(false) }
    var askQuit by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = !askQuit) {
        if (tabBarFocused) askQuit = true
        else try { tabFrs[s.tab].requestFocus() } catch (_: Exception) { askQuit = true }
    }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 40.dp, end = 40.dp, top = 10.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Logo(20)
            Spacer(Modifier.width(20.dp))
            Row(
                // On n'entre dans les onglets que par ↑ (ou Retour) : au bout d'une rangée, → ou ← ne saute plus
                // sur un onglet (ce qui changeait d'onglet sans le vouloir)
                Modifier.focusProperties {
                    enter = { dir -> if (dir == FocusDirection.Left || dir == FocusDirection.Right) FocusRequester.Cancel else tabFrs[s.tab] }
                }.focusGroup().onFocusChanged { tabBarFocused = it.hasFocus }
                    // Plus d'onglets que de place sur certaines TV : la barre défile avec le focus
                    .horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                tabs.forEachIndexed { i, label ->
                    TabItem(label, s.tab == i, Modifier.focusRequester(tabFrs[i]).onFocusChanged {
                        if (it.isFocused) {
                            // Le focus reste sur les onglets : le contenu ne le « vole » pas
                            if (s.tabFocus[i].key == null) s.tabFocus[i].key = "__tabbar"
                            if (s.tab != i) s.tab = i
                        }
                    })
                    // Netflix, Disney+ et YouTube juste après Direct
                    if (i == Screen.TAB_LIVE) shortcuts.forEachIndexed { j, (app, color) ->
                        TabItem(app.name, false, Modifier.focusRequester(shortcutFrs[j]), brand = color) {
                            Apps.open(context, app, nav)
                        }
                    }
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
        try { tabFrs[s.tab].requestFocus() } catch (_: Exception) { }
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

@Composable
private fun TabItem(label: String, selected: Boolean, modifier: Modifier, brand: Color? = null, onClick: () -> Unit = {}) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    Column(
        modifier.clip(RoundedCornerShape(18.dp))
            .background(if (focused) C.focus else brand ?: Color.Transparent)
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            label, fontSize = 14.sp,
            color = if (focused) Color.Black else if (selected || brand != null) C.text else C.dim,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
        Box(Modifier.width(18.dp).height(2.dp).background(if (selected && !focused) C.accent else Color.Transparent))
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
            items(d.rows, key = { it.id }) { row -> androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides rowSpec) {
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
            } }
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
    val app = FaouziApp.instance
    val scope = rememberCoroutineScope()
    @Suppress("UNUSED_VARIABLE") val rev = app.store.revision
    var refreshing by remember { mutableStateOf<String?>(null) }
    val creds = app.store.credentials
    val fmtLabel = when (app.store.streamFormat) { "ts" -> "TS uniquement"; "hls" -> "HLS uniquement"; else -> "Auto (HLS puis TS)" }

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
        item {
            SettingRow("Format du flux TV", fmtLabel, Modifier.remembered(mem, "format")) {
                app.store.streamFormat = when (app.store.streamFormat) { "auto" -> "ts"; "ts" -> "hls"; else -> "auto" }
            }
        }
        item { SettingRow("Langues de l'accueil", app.store.languages.joinToString(", ") { it.ifEmpty { "sans langue" } }, Modifier.remembered(mem, "langs")) { nav.push(Screen.Languages(false)) } }
        item { SettingRow("Genres préférés", "${app.store.genres.size} genre(s) choisi(s)", Modifier.remembered(mem, "genres")) { nav.push(Screen.Genres(false)) } }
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
