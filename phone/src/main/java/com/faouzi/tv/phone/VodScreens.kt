package com.faouzi.tv.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.faouzi.tv.FaouziApp
import com.faouzi.tv.data.Browse
import com.faouzi.tv.data.ContentType
import com.faouzi.tv.data.Episode
import com.faouzi.tv.data.HomeData
import com.faouzi.tv.data.HomeRow
import com.faouzi.tv.data.HomeScope
import com.faouzi.tv.data.LiveChannel
import com.faouzi.tv.data.MovieInfo
import com.faouzi.tv.data.RowKind
import com.faouzi.tv.data.SeriesInfo
import com.faouzi.tv.data.Tags
import com.faouzi.tv.data.VodItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Titre d'une rangée sans les aides de la télécommande (« ≡ ou 🔴 pour retirer »). */
private fun cleanTitle(t: String) = t.substringBefore("   ·").trim()

/** Accueil façon Netflix (même construction que sur la Fire TV). */
@Composable
fun HomeFeed(nav: Nav, scope: HomeScope) {
    val app = FaouziApp.instance
    val ver = app.catalog.version
    val rev = app.store.revision
    val ready = app.catalog.vodReady
    var data by remember(scope) { mutableStateOf<HomeData?>(app.home.cached(scope)) }
    LaunchedEffect(scope, ver, rev, ready) {
        if (!ready && data != null) return@LaunchedEffect
        data = withContext(Dispatchers.Default) {
            try { app.home.build(scope, app.home.stamp()) } catch (_: Exception) { null }
        } ?: data
    }
    val d = data
    if (d == null || (d.rows.isEmpty() && !ready)) { Centered("Chargement des films et séries…", loading = true); return }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        d.banner.firstOrNull()?.let { b -> item(key = "banner") { Banner(nav, b) } }
        items(d.rows, key = { it.id }) { row ->
            when (row.kind) {
                RowKind.BROWSE -> LangRow(nav, scope, d.langs)
                else -> PosterRow(nav, row)
            }
        }
    }
}

@Composable
private fun Banner(nav: Nav, item: VodItem) {
    val app = FaouziApp.instance
    val ctx = LocalContext.current
    Box(Modifier.fillMaxWidth().height(230.dp).clickable { nav.go(Screen.Detail(item.key)) }) {
        AsyncImage(item.backdrop ?: item.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Bg))))
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
            Text(item.title, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf(item.year, if (item.rating > 0) "★ %.1f".format(item.rating) else "").filter { it.isNotBlank() }.joinToString("  ·  "),
                color = Color.LightGray, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = {
                    if (item.type == ContentType.MOVIE) PlayerActivity.movie(ctx, item.id, app.store.progressOf(item.key)?.position ?: 0L)
                    else nav.go(Screen.Detail(item.key))
                }) { Icon(Icons.Default.PlayArrow, null); Text("Lecture") }
                val fav = app.store.isFavorite(item.key).also { app.store.revision }
                OutlinedButton(onClick = { app.store.toggleFavorite(item.key) }) {
                    Icon(if (fav) Icons.Default.Check else Icons.Default.Add, null); Text("Ma liste")
                }
            }
        }
    }
}

@Composable
private fun PosterRow(nav: Nav, row: HomeRow) {
    if (row.items.isEmpty()) return
    Column(Modifier.padding(top = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(cleanTitle(row.title), fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            row.seeAll?.let { b -> TextButton(onClick = { nav.go(Screen.Grid(b)) }) { Text("Tout voir") } }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(row.items, key = { _, it -> it.key }) { i, item ->
                Box {
                    Poster(item, progress = row.progress[item.key]?.fraction) { nav.go(Screen.Detail(item.key)) }
                    if (row.kind == RowKind.TOP10) {
                        Text("${i + 1}", fontSize = 40.sp, fontWeight = FontWeight.Black, color = Accent,
                            modifier = Modifier.align(Alignment.BottomStart).padding(start = 4.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun LangRow(nav: Nav, scope: HomeScope, langs: List<Pair<String, Int>>) {
    if (langs.isEmpty()) return
    Column(Modifier.padding(top = 14.dp)) {
        Text("Parcourir par langue", fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(langs, key = { it.first }) { (code, n) ->
                val label = Tags.langNames[code] ?: code
                AssistChip(onClick = { nav.go(Screen.Grid(Browse(label, scope, special = "lang:$code"))) }, label = { Text("$label ($n)") })
            }
        }
    }
}

@Composable
fun Poster(item: VodItem, width: Int = 112, progress: Float? = null, onClick: () -> Unit) {
    Column(Modifier.width(width.dp).clickable(onClick = onClick)) {
        Box(Modifier.width(width.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(Card)) {
            Text(item.title, fontSize = 12.sp, color = Color.Gray, modifier = Modifier.align(Alignment.Center).padding(6.dp), maxLines = 4)
            AsyncImage(item.image, item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (progress != null && progress > 0f) {
                LinearProgressIndicator(progress = { progress }, color = Accent, trackColor = Color(0x88000000),
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp))
            }
        }
        Text(item.title, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.LightGray, modifier = Modifier.padding(top = 4.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackBar(nav: Nav, title: String, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = { IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") } },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg),
    )
}

/** « Tout voir » : grille avec tri (Récents, Note, Année, A-Z). */
@Composable
fun GridScreen(nav: Nav, browse: Browse) {
    val app = FaouziApp.instance
    var sort by rememberSaveable { mutableStateOf("recent") }
    var items by remember { mutableStateOf<List<VodItem>?>(null) }
    LaunchedEffect(browse, sort, app.catalog.version) {
        items = withContext(Dispatchers.Default) { try { app.home.browse(browse, sort) } catch (_: Exception) { emptyList() } }
    }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        BackBar(nav, browse.title)
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("recent" to "Récents", "rating" to "Note", "year" to "Année", "az" to "A-Z").forEach { (k, l) ->
                FilterChip(selected = sort == k, onClick = { sort = k }, label = { Text(l) })
            }
        }
        val list = items
        when {
            list == null -> Centered("Chargement…", loading = true)
            list.isEmpty() -> Centered("Rien ici pour l'instant")
            else -> VodGrid(nav, list)
        }
    }
}

@Composable
fun VodGrid(nav: Nav, list: List<VodItem>) {
    LazyVerticalGrid(GridCells.Adaptive(108.dp), contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(list, key = { it.key }) { item ->
            BoxWithConstraints { Poster(item, width = maxWidth.value.toInt()) { nav.go(Screen.Detail(item.key)) } }
        }
    }
}

/** Fiche d'un film ou d'une série. */
@Composable
fun DetailScreen(nav: Nav, key: String) {
    val app = FaouziApp.instance
    val ctx = LocalContext.current
    val item = remember(key, app.catalog.version) { app.catalog.itemByKey(key) as? VodItem }
    if (item == null) { Column(Modifier.systemBarsPadding()) { BackBar(nav, "") ; Centered("Titre introuvable") }; return }
    val isSeries = item.type == ContentType.SERIES
    var movieInfo by remember { mutableStateOf<MovieInfo?>(app.catalog.cachedMovieInfo(item.id)) }
    var seriesInfo by remember { mutableStateOf<SeriesInfo?>(app.catalog.cachedSeriesInfo(item.id)) }
    var loadingInfo by remember { mutableStateOf(true) }
    LaunchedEffect(key) {
        try {
            if (isSeries) seriesInfo = app.catalog.seriesInfoMerged(item.id) else movieInfo = app.catalog.movieInfo(item.id)
        } catch (_: Exception) { }
        loadingInfo = false
    }
    val rev = app.store.revision
    val progress = remember(rev) { app.store.progressOf(item.key) }
    val fav = remember(rev) { app.store.isFavorite(item.key) }
    val similar = remember(key) { try { app.home.similar(item, limit = 15) } catch (_: Exception) { emptyList() } }
    var season by rememberSaveable { mutableIntStateOf(-1) }
    val remote = app.remote

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Box(Modifier.fillMaxWidth().height(260.dp)) {
                AsyncImage(movieInfo?.backdrop ?: seriesInfo?.backdrop ?: item.backdrop ?: item.image, null,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x66000000), Bg))))
                IconButton(onClick = { nav.back() }, modifier = Modifier.statusBarsPadding().padding(4.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour")
                }
                Text(item.title, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 3,
                    modifier = Modifier.align(Alignment.BottomStart).padding(16.dp))
            }
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val year = movieInfo?.year?.take(4)?.ifBlank { null } ?: seriesInfo?.year?.take(4)?.ifBlank { null } ?: item.year
                val meta = listOf(year, movieInfo?.duration.orEmpty(), if (item.rating > 0) "★ %.1f".format(item.rating) else "",
                    Tags.langNames[item.lang]?.takeIf { item.lang.isNotEmpty() } ?: "").filter { it.isNotBlank() }
                Text(meta.joinToString("  ·  "), color = Color.LightGray, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(modifier = Modifier.weight(1f), onClick = {
                        if (!isSeries) PlayerActivity.movie(ctx, item.id, progress?.position ?: 0L)
                        else {
                            val info = seriesInfo ?: return@Button
                            val ep = progress?.episodeId?.let { id -> info.episodes.firstOrNull { it.id == id } } ?: info.episodes.firstOrNull() ?: return@Button
                            PlayerActivity.episode(ctx, item.id, ep.id, if (ep.id == progress?.episodeId) progress?.position ?: 0L else 0L)
                        }
                    }) {
                        Icon(Icons.Default.PlayArrow, null)
                        Text(when {
                            progress != null && isSeries && progress.episodeNum > 0 -> "Reprendre S${progress.season}É${progress.episodeNum}"
                            progress != null -> "Reprendre"
                            else -> "Lecture"
                        }, maxLines = 1)
                    }
                    OutlinedButton(onClick = { app.store.toggleFavorite(item.key) }) {
                        Icon(if (fav) Icons.Default.Check else Icons.Default.Add, null); Text("Ma liste")
                    }
                }
                OutlinedButton(onClick = { remote.openOnTv(item.key) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Tv, null); Spacer(Modifier.width(6.dp)); Text("Ouvrir sur la télé (FaouziTV)")
                }
                if (remote.state == FireRemote.State.ERROR) Text(remote.message, color = Color(0xFFFF6B6B), fontSize = 12.sp)
                val plot = (movieInfo?.plot ?: seriesInfo?.plot)?.ifBlank { null } ?: item.plot
                if (plot.isNotBlank()) Text(plot, color = Color(0xFFDDDDDD), fontSize = 14.sp)
                val cast = movieInfo?.cast ?: seriesInfo?.cast
                if (!cast.isNullOrBlank()) Text("Avec : $cast", color = Color.Gray, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                movieInfo?.director?.takeIf { it.isNotBlank() }?.let { Text("Réalisation : $it", color = Color.Gray, fontSize = 12.sp) }
                if (loadingInfo && isSeries && seriesInfo == null) LinearProgressIndicator(color = Accent, modifier = Modifier.fillMaxWidth())
            }
        }
        val info = seriesInfo
        if (isSeries && info != null && info.episodes.isNotEmpty()) {
            val seasons = info.seasons
            val cur = if (season in seasons) season else (progress?.season?.takeIf { it in seasons } ?: seasons.first())
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(seasons) { s ->
                        FilterChip(selected = s == cur, onClick = { season = s }, label = { Text(if (s == 0) "Bonus" else "Saison $s") })
                    }
                }
            }
            items(info.episodes.filter { it.season == cur }, key = { it.id }) { ep ->
                EpisodeLine(ep, current = ep.id == progress?.episodeId) {
                    PlayerActivity.episode(ctx, item.id, ep.id, if (ep.id == progress?.episodeId) progress?.position ?: 0L else 0L)
                }
            }
        }
        if (similar.isNotEmpty()) {
            item {
                Text("Titres similaires", fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.padding(16.dp, 18.dp, 16.dp, 6.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(similar, key = { it.key }) { s -> Poster(s) { nav.go(Screen.Detail(s.key)) } }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun EpisodeLine(ep: Episode, current: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(128.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(6.dp)).background(Card)) {
            AsyncImage(ep.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Icon(Icons.Default.PlayCircle, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(32.dp))
        }
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text("${ep.episodeNum}. " + ep.title.ifBlank { "Épisode ${ep.episodeNum}" }, fontWeight = FontWeight.SemiBold,
                color = if (current) Accent else Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val extra = listOf(if (ep.durationSecs > 0) "${ep.durationSecs / 60} min" else "", Tags.langNames[ep.lang]?.takeIf { ep.lang.isNotEmpty() } ?: "")
                .filter { it.isNotBlank() }.joinToString(" · ")
            if (extra.isNotEmpty()) Text(extra, color = Color.Gray, fontSize = 12.sp)
            if (ep.plot.isNotBlank()) Text(ep.plot, color = Color.LightGray, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Recherche tolérante (chaînes, films, séries) : même index que sur la Fire TV. */
@Composable
fun SearchScreen(nav: Nav) {
    val app = FaouziApp.instance
    val ctx = LocalContext.current
    var q by rememberSaveable { mutableStateOf("") }
    var res by remember { mutableStateOf<Triple<List<LiveChannel>, List<VodItem>, List<VodItem>>?>(null) }
    LaunchedEffect(q, app.catalog.version) {
        if (q.trim().length < 2) { res = null; return@LaunchedEffect }
        delay(250)
        res = withContext(Dispatchers.Default) { try { app.catalog.search(q) } catch (_: Exception) { null } }
    }
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        BackBar(nav, "Recherche")
        OutlinedTextField(q, { q = it }, placeholder = { Text("Film, série, chaîne…") }, singleLine = true,
            leadingIcon = { Icon(Icons.Default.Search, null) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp))
        val r = res
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (r != null) {
                if (r.first.isNotEmpty()) {
                    item { SectionTitle("Chaînes") }
                    items(r.first.take(20), key = { it.key }) { ch ->
                        ChannelLine(ch, null) { PlayerActivity.live(ctx, ch.id, r.first.map { it.id }) }
                    }
                }
                listOf("Films" to r.second, "Séries" to r.third).forEach { (label, list) ->
                    if (list.isNotEmpty()) {
                        item { SectionTitle(label) }
                        item {
                            LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(list, key = { it.key }) { v -> Poster(v) { nav.go(Screen.Detail(v.key)) } }
                            }
                        }
                    }
                }
                if (r.first.isEmpty() && r.second.isEmpty() && r.third.isEmpty()) item { Centered("Aucun résultat") }
            }
        }
    }
}

@Composable
fun SectionTitle(t: String) {
    Text(t, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.padding(start = 14.dp, top = 16.dp, bottom = 6.dp))
}
