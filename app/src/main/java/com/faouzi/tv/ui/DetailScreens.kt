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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.faouzi.tv.FaouziApp
import com.faouzi.tv.data.ContentType
import com.faouzi.tv.data.Episode
import com.faouzi.tv.data.MovieInfo
import com.faouzi.tv.data.SeriesInfo

private val sortLabels = mapOf("recent" to "Récents", "rating" to "Note", "year" to "Année", "az" to "A-Z")

@Composable
fun CategoryGridScreen(s: Screen.CategoryGrid, nav: Nav) {
    val app = FaouziApp.instance
    val cat = app.catalog.category(s.type, s.categoryId)
    var sort by rememberSaveable { mutableStateOf("recent") }
    val items = remember(app.catalog.version, sort) { app.catalog.itemsOfCategory(s.type, s.categoryId, sort) }
    @Suppress("UNUSED_VARIABLE") val rev = app.store.revision
    Column(Modifier.fillMaxSize().padding(top = 20.dp)) {
        Row(Modifier.padding(horizontal = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(cat?.name ?: "Catégorie", color = C.text, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
            Text(titres(items.size), color = C.dim, fontSize = 14.sp)
            Spacer(Modifier.width(16.dp))
            TvButton("Tri : ${sortLabels[sort]}", {
                sort = when (sort) { "recent" -> "rating"; "rating" -> "year"; "year" -> "az"; else -> "recent" }
            }, Modifier.remembered(s.focus, "sort"))
        }
        LazyVerticalGrid(
            GridCells.Adaptive(112.dp),
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(items.distinctBy { it.key }, key = { it.key }) { item ->
                PosterCard(
                    item, { openItem(item, nav) },
                    Modifier.remembered(s.focus, item.key, initial = item == items.first()),
                    progress = app.store.progressOf(item.key)?.fraction,
                    width = 104.dp,
                )
            }
        }
    }
}

@Composable
fun BrowseGridScreen(s: Screen.BrowseGrid, nav: Nav) {
    BrowseGrid(s.browse, nav, s.focus, showTitle = true)
}

/** Grille « Voir tout » (genre, nouveautés, Ma liste…) avec choix du tri. */
@Composable
fun BrowseGrid(b: com.faouzi.tv.data.Browse, nav: Nav, mem: FocusMemory, showTitle: Boolean) {
    val app = FaouziApp.instance
    var sort by rememberSaveable { mutableStateOf("recent") }
    val fixedOrder = b.special == "marvel" || b.special == "dragon-ball" || b.special == "one-piece"
    val rev = app.store.revision
    val items by androidx.compose.runtime.produceState<List<com.faouzi.tv.data.VodItem>?>(null, app.catalog.version, rev, sort) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { app.home.browse(b, sort) }
    }
    val list = items
    Column(Modifier.fillMaxSize().padding(top = if (showTitle) 20.dp else 6.dp)) {
        Row(Modifier.padding(horizontal = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (showTitle) b.title else "", color = C.text, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
            if (list != null) Text(titres(list.size) + if (b.special == "mylist" && list.isNotEmpty()) "   ·   ≡ ou 🔴 pour retirer" else "", color = C.dim, fontSize = 14.sp)
            Spacer(Modifier.width(16.dp))
            if (fixedOrder) {
                val orderLabel = when (b.special) {
                    "marvel" -> "Année de sortie · récent → ancien"
                    "dragon-ball" -> "Histoire : Original → Kai → Daima → Super"
                    else -> "Animée → Prises de vues réelles → Autres"
                }
                Text(orderLabel, color = C.dim, fontSize = 14.sp)
            } else TvButton("Tri : ${sortLabels[sort]}", {
                sort = when (sort) { "recent" -> "rating"; "rating" -> "year"; "year" -> "az"; else -> "recent" }
            }, Modifier.remembered(mem, "sort", initial = list.isNullOrEmpty()))
        }
        when {
            list == null -> Text("Chargement…", color = C.dim, modifier = Modifier.padding(48.dp))
            list.isEmpty() -> Text(when {
                b.special == "mylist" -> "Ta liste est vide. Ajoute des films et séries avec « Ma liste » sur leur fiche."
                b.special?.startsWith("actor:") == true && app.store.tmdbKey.isBlank() ->
                    "Pour voir les films d'un acteur, ajoute ta clé TMDB : Réglages › Titres et résumés en français (TMDB)."
                b.special?.startsWith("actor:") == true -> "Aucun autre film ou série de cet acteur dans ton abonnement (ou pas de connexion à TMDB)."
                fixedOrder && !app.catalog.vodReady -> "Catalogue en cours de chargement…"
                fixedOrder -> "Aucun titre compatible dans le catalogue et les langues actuels."
                else -> "Rien ici pour l'instant."
            }, color = C.dim, modifier = Modifier.padding(48.dp))
            else -> {
              // Dédoublonné une seule fois (et non à chaque redessin) : ces grilles font parfois des milliers de titres
              val unique = remember(list) { list.distinctBy { it.key } }
              val firstKey = list.first().key
              LazyVerticalGrid(
                GridCells.Adaptive(112.dp),
                contentPadding = PaddingValues(horizontal = 48.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(unique, key = { it.key }) { item ->
                    PosterCard(
                        item, { openItem(item, nav) },
                        Modifier.remembered(mem, item.key, initial = item.key == firstKey).let { m ->
                            // Ma liste : ≡ ou touche rouge retire le titre (comme « Continuer à regarder »)
                            if (b.special != "mylist") m else m.onPreviewKeyEvent { e ->
                                if (!isMenuKey(e.nativeKeyEvent.keyCode)) return@onPreviewKeyEvent false
                                if (e.type == KeyEventType.KeyUp) toggleMyList(item)
                                true
                            }
                        },
                        progress = app.store.progressOf(item.key)?.fraction,
                        subtitle = if (b.special == "dragon-ball") com.faouzi.tv.data.DragonStory.label(item)
                            else if (b.special == "one-piece") com.faouzi.tv.data.OnePieceShelf.label(item)
                            else if (app.store.hasNewEpisode(item)) "Nouvel épisode" else null,
                    )
                }
              }
            }
        }
    }
}

@Composable
fun AllCategoriesScreen(s: Screen.AllCategories, nav: Nav) {
    val app = FaouziApp.instance
    val cats = remember(app.catalog.version) { app.catalog.visibleCategories(s.type) }
    Column(Modifier.fillMaxSize().padding(top = 20.dp)) {
        Text("Toutes les catégories", color = C.text, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 48.dp))
        LazyVerticalGrid(
            GridCells.Adaptive(180.dp),
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(cats.distinctBy { it.key }, key = { it.key }) { c ->
                CategoryTile(c, { nav.push(Screen.CategoryGrid(s.type, c.id)) }, Modifier.remembered(s.focus, c.key, initial = c == cats.first()), count = app.catalog.countOf(c))
            }
        }
    }
}

@Composable
private fun Backdrop(url: String?) {
    Box(Modifier.fillMaxSize()) {
        if (url != null) AsyncImage(com.faouzi.tv.util.Img.backdrop(url), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0.0f to C.bg, 0.55f to Color(0xDD0B0B0F), 1f to Color(0x550B0B0F))))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to C.bg)))
    }
}

@Composable
fun MovieDetailScreen(s: Screen.MovieDetail, nav: Nav) {
    val app = FaouziApp.instance
    val item = app.catalog.movie(s.movieId)
    if (item == null) { Text("Film introuvable", color = C.text, modifier = Modifier.padding(48.dp)); return }
    var info by remember { mutableStateOf<MovieInfo?>(app.catalog.cachedMovieInfo(item.id)) }
    LaunchedEffect(item.id) { if (info == null) info = app.catalog.movieInfo(item.id) }
    @Suppress("UNUSED_VARIABLE") val rev = app.store.revision
    // Reprise partagée entre les versions (VO commencée, VF reprise à la même minute)
    val p = app.store.progressOf(item.key) ?: sharedProgress(item)
    val fav = app.store.isFavorite(item.key)
    val i = info

    val similar by androidx.compose.runtime.produceState(emptyList<com.faouzi.tv.data.VodItem>(), item.key, app.catalog.version) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { app.home.similar(item) }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val watched = app.store.isFinished(item.key)
    val versions by androidx.compose.runtime.produceState(emptyList<com.faouzi.tv.data.VodItem>(), item.key, app.catalog.version) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { app.catalog.versionsOf(item) }
    }

    Box(Modifier.fillMaxSize()) {
        Backdrop(i?.backdrop ?: item.backdrop)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 36.dp, bottom = 24.dp)) {
          item(key = "top") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(170.dp, 255.dp).clip(RoundedCornerShape(8.dp)).background(C.surface)) {
                if (item.image != null) AsyncImage(com.faouzi.tv.util.Img.poster(item.image), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(32.dp))
            Column(Modifier.weight(1f)) {
                Text(i?.frTitle?.ifBlank { null } ?: item.title, color = C.text, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val meta = listOfNotNull(
                    metaOf(item, i?.year?.ifBlank { null } ?: item.yearInt.takeIf { it > 0 }?.toString() ?: item.year, i?.genre ?: item.genre).ifBlank { null },
                    i?.duration?.takeIf { it.isNotBlank() },
                    if (watched) "✓ Vu" else null,
                ).joinToString("  •  ")
                Text(meta, color = C.accent, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
                Text(i?.plot?.ifBlank { null } ?: item.plot.ifBlank { "Pas de résumé." }, color = C.dim, fontSize = 14.sp, maxLines = 5, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                i?.cast?.takeIf { it.isNotBlank() }?.let { Text("Avec : $it", color = C.dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp)) }
                i?.director?.takeIf { it.isNotBlank() }?.let { Text("Réalisation : $it", color = C.dim, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(top = 2.dp)) }
                Spacer(Modifier.height(14.dp))
                if (p != null) {
                    ProgressLine(p.fraction, Modifier.width(300.dp))
                    Text("Reste ${formatTime(p.duration - p.position)}", color = C.dim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (p != null) {
                        TvButton("▶  Reprendre", {
                            nav.push(Screen.Player(PlayRequest(ContentType.MOVIE, item.id, item.ext, p.position)))
                        }, Modifier.remembered(s.focus, "play", initial = true), primary = true)
                        TvButton("↺  Début", {
                            nav.push(Screen.Player(PlayRequest(ContentType.MOVIE, item.id, item.ext, 0)))
                        }, Modifier.remembered(s.focus, "restart"))
                    } else {
                        TvButton("▶  Lecture", {
                            nav.push(Screen.Player(PlayRequest(ContentType.MOVIE, item.id, item.ext, 0)))
                        }, Modifier.remembered(s.focus, "play", initial = true), primary = true)
                    }
                    TvButton(if (fav) "✓  Ma liste" else "＋  Ma liste", { app.store.toggleFavorite(item.key) }, Modifier.remembered(s.focus, "fav"))
                    LikeButton(item, Modifier.remembered(s.focus, "like"))
                    i?.trailer?.takeIf { it.isNotBlank() }?.let { t ->
                        TvButton("Bande-annonce", { openTrailer(context, t, nav) }, Modifier.remembered(s.focus, "trailer"))
                    }
                    TvButton(if (watched) "Pas vu" else "Vu", { app.store.setWatched(item.key, !watched) }, Modifier.remembered(s.focus, "watched"))
                    if (p != null) TvButton("Retirer de « Continuer »", { removeEverywhere(item); nav.toast = "Retiré de « Continuer à regarder »" }, Modifier.remembered(s.focus, "rm"))
                }
                if (versions.size > 1) {
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Versions :", color = C.dim, fontSize = 13.sp)
                        versions.take(6).forEach { v ->
                            TvButton(versionName(v), { if (v.id != item.id) nav.replaceTop(Screen.MovieDetail(v.id)) },
                                Modifier.remembered(s.focus, "v/${v.id}"), selected = v.id == item.id)
                        }
                    }
                }
            }
            }
          }
          item(key = "cast") { CastRow(i?.cast, s.focus, nav) }
          item(key = "similar") {
            PosterRow("Titres similaires", similar, "sim", s.focus, { openItem(it, nav) }, {})
          }
        }
    }
}

/** 👍 « J'aime » : goût positif fort pour les recommandations (jamais de négatif). */
@Composable
fun LikeButton(item: com.faouzi.tv.data.VodItem, modifier: Modifier) {
    val app = FaouziApp.instance
    var likedNow by remember(item.key) { mutableStateOf(false) }
    val liked = likedNow || app.store.isLiked(item.key)
    TvButton(if (liked) "👍  J'aime ✓" else "👍  J'aime", {
        if (!liked) { app.store.like(item.key, app.catalog.categoryOf(item), item.genreIds); likedNow = true }
    }, modifier, selected = liked)
}

/** Lance la bande-annonce dans le lecteur YouTube préféré. */
fun openTrailer(context: android.content.Context, trailer: String, nav: Nav) {
    val id = trailer.substringAfter("v=").substringAfterLast('/').substringBefore('&').trim()
    Apps.openYouTubeVideo(context, id, nav)
}

@Composable
fun SeriesDetailScreen(s: Screen.SeriesDetail, nav: Nav) {
    val app = FaouziApp.instance
    val item = app.catalog.seriesItem(s.seriesId)
    if (item == null) { Text("Série introuvable", color = C.text, modifier = Modifier.padding(48.dp)); return }
    var info by remember { mutableStateOf<SeriesInfo?>(app.catalog.cachedSeriesInfo(item.id)) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(item.key) { app.store.markSeriesSeen(item) }
    LaunchedEffect(item.id, attempt) { if (info == null) { failed = false; info = app.catalog.seriesInfoMerged(item.id); failed = info == null } }
    @Suppress("UNUSED_VARIABLE") val rev = app.store.revision
    // Reprise partagée entre les versions (VO commencée, VF reprise à la même minute)
    val p = app.store.progressOf(item.key) ?: sharedProgress(item)
    val fav = app.store.isFavorite(item.key)
    val i = info
    var season by rememberSaveable { mutableStateOf(-1) }
    var tab by rememberSaveable { mutableStateOf(0) }
    if (i != null && season == -1) season = p?.season?.takeIf { it in i.seasons } ?: i.seasons.firstOrNull() ?: 0

    fun play(ep: Episode, from: Long) {
        nav.push(Screen.Player(PlayRequest(ContentType.SERIES, item.id, ep.ext, from, ep.id, ep.season, ep.episodeNum, ep.title)))
    }

    Box(Modifier.fillMaxSize()) {
        Backdrop(i?.backdrop ?: item.backdrop ?: item.image)
        Column(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(start = 48.dp, end = 0.dp, top = 24.dp)) {
            Text(i?.frTitle?.ifBlank { null } ?: item.title, color = C.text, fontSize = 28.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(metaOf(item, i?.year?.ifBlank { null } ?: item.year, i?.genre?.ifBlank { null } ?: item.genre), color = C.accent, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            // Catégorie et nom chez le fournisseur : savoir si c'est la VF, la VO…
            app.catalog.categoryOf(item)?.let { c -> Text("${c.name}  ·  ${item.name}", color = C.dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)) }
            Text((i?.plot?.ifBlank { null } ?: item.plot).ifBlank { "" }, color = C.dim, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(620.dp).padding(top = 8.dp))
            Spacer(Modifier.height(12.dp))
            Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(end = 48.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val resumeEp = i?.episodes?.firstOrNull { it.id == p?.episodeId }
                val firstEp = i?.let { com.faouzi.tv.data.DragonStory.orderedEpisodes(it.episodes).firstOrNull() }
                // Un seul bouton principal, toujours présent (même pendant le chargement des épisodes) :
                // le focus y reste, et OK ne peut plus tomber par erreur sur « Ma liste »
                val playLabel = when {
                    p != null -> "▶  Reprendre S${p.season}É${p.episodeNum}"
                    firstEp != null -> "▶  Lecture ${firstEp.label}"
                    failed -> "↻  Réessayer"
                    else -> "Chargement…"
                }
                TvButton(playLabel, {
                    when {
                        p != null -> if (resumeEp != null) play(resumeEp, p.position)
                            else nav.push(Screen.Player(PlayRequest(ContentType.SERIES, item.id, p.ext, p.position, p.episodeId, p.season, p.episodeNum)))
                        firstEp != null -> play(firstEp, 0)
                        failed -> attempt++
                        else -> {}
                    }
                }, Modifier.remembered(s.focus, "play", initial = true), primary = true)
                TvButton(if (fav) "✓  Ma liste" else "＋  Ma liste", { app.store.toggleFavorite(item.key) },
                    Modifier.remembered(s.focus, "fav"))
                LikeButton(item, Modifier.remembered(s.focus, "like"))
                val context = androidx.compose.ui.platform.LocalContext.current
                i?.trailer?.takeIf { it.isNotBlank() }?.let { t ->
                    TvButton("Bande-annonce", { openTrailer(context, t, nav) }, Modifier.remembered(s.focus, "trailer"))
                }
                if (p != null) TvButton("Retirer de « Continuer »", { removeEverywhere(item) }, Modifier.remembered(s.focus, "rm"))
                val castNames = remember(i?.cast) { com.faouzi.tv.util.Credits.names(i?.cast) }
                if (castNames.isNotEmpty()) TvButton("Distribution ›", { nav.push(Screen.Cast(i?.frTitle?.ifBlank { null } ?: item.title, castNames)) },
                    Modifier.remembered(s.focus, "cast"))
            }
            // Même série dans d'autres langues (VF, VOSTFR, VO…) : comme pour les films
            val versions by androidx.compose.runtime.produceState(emptyList<com.faouzi.tv.data.VodItem>(), item.key, app.catalog.version) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { app.catalog.versionsOf(item) }
            }
            if (versions.size > 1) {
                Row(Modifier.padding(top = 10.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(end = 48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Versions :", color = C.dim, fontSize = 13.sp)
                    versions.take(6).forEach { v ->
                        TvButton(versionName(v), { if (v.id != item.id) nav.replaceTop(Screen.SeriesDetail(v.id)) },
                            Modifier.remembered(s.focus, "v/${v.id}"), selected = v.id == item.id)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            if (i == null) {
                Text(if (failed) "Impossible de charger les épisodes." else "Chargement des épisodes…", color = C.dim, fontSize = 14.sp)
            } else {
                // Comme myCANAL : onglets Épisodes / À voir aussi / Bande-annonce, saisons, grandes vignettes d'épisodes
                val trailer = i.trailer.takeIf { it.isNotBlank() }
                val context = androidx.compose.ui.platform.LocalContext.current
                // En remontant des saisons / épisodes, on revient sur l'onglet affiché (pas celui d'à côté,
                // qui changeait l'onglet tout seul)
                val tabFr = remember { List(3) { androidx.compose.ui.focus.FocusRequester() } }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SeriesTab("ÉPISODES", tab == 0, Modifier.remembered(s.focus, "tab/0").focusRequester(tabFr[0])) { tab = 0 }
                    SeriesTab("À VOIR AUSSI", tab == 1, Modifier.remembered(s.focus, "tab/1").focusRequester(tabFr[1])) { tab = 1 }
                    if (trailer != null) SeriesTab("BANDE-ANNONCE", tab == 2, Modifier.remembered(s.focus, "tab/2").focusRequester(tabFr[2]), { openTrailer(context, trailer, nav) }) { tab = 2 }
                }
                Spacer(Modifier.height(12.dp))
                when (tab) {
                    0 -> {
                        // En remontant d'un épisode : sur la saison affichée (sinon la saison d'au-dessus changeait la liste)
                        val seasonFr = remember(i) { HashMap<Int, androidx.compose.ui.focus.FocusRequester>() }
                        Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(end = 48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            i.seasons.forEach { sn -> SeasonChip(if (sn == 0) "Épisodes spéciaux" else "Saison $sn", sn == season, Modifier.focusProperties { up = tabFr[0] }.focusRequester(seasonFr.getOrPut(sn) { androidx.compose.ui.focus.FocusRequester() }).remembered(s.focus, "s/$sn")) { season = sn } }
                        }
                        val eps = remember(i, season) { com.faouzi.tv.data.DragonStory.orderedEpisodes(i.episodes.filter { it.season == season }).distinctBy { it.id } }
                        val fr by androidx.compose.runtime.produceState(emptyMap<Int, com.faouzi.tv.data.Tmdb.Ep>(), i, season) {
                            value = app.catalog.episodesFr(i, season)
                        }
                        Text("Saison de ${eps.size} épisode${if (eps.size > 1) "s" else ""}   ·   ≡ ou 🔴 : marquer vu / pas vu",
                            color = C.dim, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp, bottom = 8.dp))
                        androidx.compose.runtime.key(season) {
                            androidx.compose.foundation.lazy.LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                contentPadding = PaddingValues(end = 48.dp, bottom = 24.dp),
                            ) {
                                items(eps, key = { it.id }) { ep ->
                                    val ep_p = app.store.progressOf("ep:${ep.id}")
                                    val watched = app.store.isFinished("ep:${ep.id}")
                                    EpisodeCard(
                                        ep, fr[ep.episodeNum], watched, ep_p?.takeIf { !watched }?.fraction,
                                        isCurrent = ep.id == p?.episodeId,
                                        modifier = Modifier.focusProperties { seasonFr[season]?.let { up = it } }.remembered(s.focus, "e/${ep.id}").onKeyEvent { e ->
                                            val c = e.nativeKeyEvent.keyCode
                                            if (isMenuKey(c)) {
                                                if (e.type == KeyEventType.KeyUp) {
                                                    app.store.setWatched("ep:${ep.id}", !watched)
                                                    nav.toast = if (!watched) "Épisode marqué comme vu" else "Épisode marqué comme pas vu"
                                                }
                                                true
                                            } else false
                                        },
                                    ) { play(ep, if (watched) 0 else ep_p?.position ?: 0) }
                                }
                            }
                        }
                    }
                    1 -> {
                        val similar by androidx.compose.runtime.produceState(emptyList<com.faouzi.tv.data.VodItem>(), item.key, app.catalog.version) {
                            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { app.home.similar(item) }
                        }
                        androidx.compose.foundation.layout.Box(Modifier.padding(bottom = 24.dp).offset(x = (-48).dp)) {
                            if (similar.isEmpty()) Text("Rien de similaire trouvé.", color = C.dim, fontSize = 14.sp, modifier = Modifier.padding(start = 48.dp))
                            else PosterRow("", similar, "sim", s.focus, { openItem(it, nav) }, {})
                        }
                    }
                    else -> Text("OK sur « Bande-annonce » pour la regarder (appli YouTube).", color = C.dim, fontSize = 14.sp, modifier = Modifier.padding(bottom = 24.dp))
                }
            }
        }
    }
}

/** Onglet de la fiche série : sélectionné dès qu'il a le focus (comme les saisons). */
@Composable
private fun SeriesTab(text: String, selected: Boolean, modifier: Modifier, onClick: (() -> Unit)? = null, onFocus: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocus() }
    Box(
        modifier.clip(RoundedCornerShape(6.dp))
            .background(if (focused) C.focus else if (selected) C.accent else Color.Transparent)
            .clickable(interactionSource = src, indication = null) { onClick?.invoke() ?: onFocus() }
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) { Text(text, color = if (focused) Color.Black else C.text, fontSize = 15.sp, fontWeight = FontWeight.Black) }
}

@Composable
internal fun SeasonChip(text: String, selected: Boolean, modifier: Modifier, onFocus: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocus() }
    Box(
        modifier.clip(RoundedCornerShape(6.dp))
            .background(if (focused) C.focus else if (selected) C.surface2 else Color.Transparent)
            .clickable(interactionSource = src, indication = null) { onFocus() }
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) { Text(text, color = if (focused) Color.Black else C.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
}

/** Grande vignette d'épisode : image, « Épisode N », durée, titre et résumé en français (TMDB si dispo). */
@Composable
internal fun EpisodeCard(ep: Episode, fr: com.faouzi.tv.data.Tmdb.Ep?, watched: Boolean, progress: Float?, isCurrent: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val title = fr?.title?.takeIf { it.isNotBlank() && !it.matches(Regex("(?i)(épisode|episode)\\s*\\d+")) }
        ?: ep.title.takeIf { it.isNotBlank() && !it.contains(Regex("(?i)S\\d+\\s*E\\d+")) }
    val plot = fr?.overview?.takeIf { it.isNotBlank() } ?: ep.plot.takeIf { com.faouzi.tv.util.LangGuess.nonLatinShare(it) < 0.3 }.orEmpty()
    val minutes = ep.durationSecs.takeIf { it > 0 }?.let { it / 60 } ?: fr?.minutes?.takeIf { it > 0 }
    Column(modifier.width(280.dp).clickable(interactionSource = src, indication = null, onClick = onClick)) {
        Box(
            Modifier.size(280.dp, 158.dp).clip(RoundedCornerShape(8.dp)).background(C.surface)
                .then(if (focused) Modifier.background(C.focus).padding(3.dp) else Modifier),
        ) {
            val img = ep.image ?: fr?.still
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)).background(C.surface)) {
                if (img != null) AsyncImage(img, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(Modifier.align(Alignment.Center).size(44.dp).clip(RoundedCornerShape(22.dp)).background(Color(0x88000000)), contentAlignment = Alignment.Center) {
                    Text("▶", color = Color.White, fontSize = 18.sp)
                }
                if (watched) Text("✓ Vu", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xCC000000)).padding(horizontal = 6.dp, vertical = 2.dp))
                if (progress != null && progress > 0f) ProgressLine(progress, Modifier.align(Alignment.BottomCenter))
                langBadge(ep.lang)?.let { b ->
                    LangTag(b, Modifier.align(Alignment.TopEnd).padding(6.dp), 10.sp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Épisode ${ep.episodeNum}", color = if (isCurrent) C.accent else C.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        if (minutes != null) Text("$minutes min", color = C.dim, fontSize = 12.sp)
        if (title != null) Text(title, color = C.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        if (plot.isNotBlank()) Text(plot, color = C.dim, fontSize = 12.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, lineHeight = 16.sp)
    }
}


/** Rangée « Distribution » : OK sur un acteur ouvre ses films et séries disponibles. */
@Composable
fun CastRow(cast: String?, mem: FocusMemory, nav: Nav) {
    val names = remember(cast) { com.faouzi.tv.util.Credits.names(cast) }
    if (names.isEmpty()) return
    Column {
        RowTitle("Distribution")
        androidx.compose.foundation.lazy.LazyRow(
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(names, key = { it }) { n -> TextTile(n, "Voir ses films ›", { openActor(n, nav) }, Modifier.remembered(mem, "cast/$n")) }
        }
    }
}

fun openActor(name: String, nav: Nav) {
    nav.push(Screen.BrowseGrid(com.faouzi.tv.data.Browse("Avec $name", com.faouzi.tv.data.HomeScope.ALL, special = "actor:$name")))
}

/** Distribution d'une série (la fiche série n'a pas la place pour une rangée). */
@Composable
fun CastScreen(s: Screen.Cast, nav: Nav) {
    Column(Modifier.fillMaxSize().padding(top = 36.dp)) {
        Text("Distribution · ${s.title}", color = C.text, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 48.dp))
        LazyVerticalGrid(
            GridCells.Adaptive(170.dp),
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(s.names, key = { it }) { n -> TextTile(n, "Voir ses films ›", { openActor(n, nav) }, Modifier.remembered(s.focus, n, initial = n == s.names.first())) }
        }
    }
}

/** Progression d'une autre version du même titre (la plus récente), si celle-ci n'en a pas. */
@Composable
fun sharedProgress(item: com.faouzi.tv.data.VodItem): com.faouzi.tv.data.Progress? {
    val app = FaouziApp.instance
    val others = remember(item.key, app.catalog.version) { app.catalog.versionsOf(item).filter { it.id != item.id } }
    return others.mapNotNull { app.store.progressOf(it.key) }.maxByOrNull { it.updatedAt }
}

/** Retire un titre de « Continuer à regarder », toutes versions confondues. */
fun removeEverywhere(item: com.faouzi.tv.data.VodItem) {
    val app = FaouziApp.instance
    app.store.removeFromContinue(item.key)
    app.catalog.versionsOf(item).forEach { if (it.id != item.id) app.store.removeFromContinue(it.key) }
}
