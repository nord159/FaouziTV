package com.faouzi.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.faouzi.tv.FaouziApp
import com.faouzi.tv.data.ContentType
import com.faouzi.tv.data.Episode
import com.faouzi.tv.data.HomeRow
import com.faouzi.tv.data.VodItem

/** Une case de la saga : un épisode d'une des séries, ou un film. */
private class SagaEntry(val item: VodItem, val ep: Episode?) {
    val key: String get() = if (ep != null) "ep:${ep.id}" else item.key
}

/** Épisodes d'une série dans l'ordre (sans les épisodes spéciaux, sauf s'il n'y a que ça). */
internal fun sagaEpisodes(info: com.faouzi.tv.data.SeriesInfo): List<Episode> {
    val eps = info.episodes.distinctBy { it.id }
    return eps.filter { it.season > 0 }.ifEmpty { eps }
}

/**
 * Saga en une seule « grande série » : tous les épisodes (et films) à la suite, de la première partie à la
 * dernière, sans coupure. OK = lecture de cet épisode ; la lecture enchaîne ensuite toute seule, d'une série
 * à la suivante. La rangée s'ouvre sur l'épisode où on en est.
 */
@Composable
fun SagaRow(row: HomeRow, nav: Nav, mem: FocusMemory) {
    val app = FaouziApp.instance
    val rev = app.store.revision
    // Épisodes chargés partie par partie (la rangée grandit au fur et à mesure)
    var done by remember(row.items) { androidx.compose.runtime.mutableStateOf(false) }
    val entries by produceState(row.items.takeWhile { it.type == ContentType.MOVIE }.map { SagaEntry(it, null) }, row.items) {
        val out = ArrayList<SagaEntry>()
        for (part in row.items) {
            if (part.type == ContentType.MOVIE) { out += SagaEntry(part, null); continue }
            // Série introuvable chez le fournisseur : on passe à la suite (on ne garde que ce qui marche)
            val info = try { app.catalog.cachedSeriesInfo(part.id) ?: app.catalog.seriesInfoMerged(part.id) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
            if (info != null) sagaEpisodes(info).forEach { out += SagaEntry(part, it) }
            value = ArrayList(out)
        }
        value = out
        done = true
    }
    if (entries.isEmpty()) return
    // Où on en est : le dernier épisode commencé (ou le suivant s'il est fini)
    val resumeAt = remember(entries, rev) {
        val last = entries.indexOfLast { app.store.isFinished(it.key) || app.store.progressOf(it.key) != null }
        when {
            last < 0 -> 0
            app.store.isFinished(entries[last].key) -> (last + 1).coerceAtMost(entries.lastIndex)
            else -> last
        }
    }
    val state = rememberLazyListState()
    // Une seule fois, quand toute la saga est chargée : la rangée se place sur l'épisode en cours
    LaunchedEffect(row.id, done) {
        if (done && resumeAt > 0 && state.firstVisibleItemIndex == 0) state.scrollToItem(resumeAt)
    }
    Column {
        RowTitle("${row.title}   ·   toute la saga dans l'ordre (${entries.size})")
        LazyRow(
            state = state,
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(entries, key = { it.key + "/" + it.item.key }) { e ->
                val watched = app.store.isFinished(e.key)
                val p = app.store.progressOf(e.key)
                SagaCard(
                    e, watched, p?.fraction?.takeIf { !watched },
                    Modifier.remembered(mem, "${row.id}/${e.key}").onPreviewKeyEvent { ev ->
                        if (e.ep == null || !isMenuKey(ev.nativeKeyEvent.keyCode)) return@onPreviewKeyEvent false
                        if (ev.type == KeyEventType.KeyUp) {
                            app.store.setWatched(e.key, !watched)
                            nav.toast = if (!watched) "Épisode marqué comme vu" else "Épisode marqué comme pas vu"
                        }
                        true
                    },
                ) {
                    val from = if (watched) 0L else p?.position ?: 0L
                    val ep = e.ep
                    if (ep == null) nav.push(Screen.Player(PlayRequest(ContentType.MOVIE, e.item.id, e.item.ext, from)))
                    else nav.push(Screen.Player(PlayRequest(ContentType.SERIES, e.item.id, ep.ext, from, ep.id, ep.season, ep.episodeNum, ep.title)))
                }
            }
        }
    }
}

@Composable
private fun SagaCard(e: SagaEntry, watched: Boolean, progress: Float?, modifier: Modifier, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val ep = e.ep
    val img = ep?.image ?: e.item.backdrop ?: e.item.image
    Column(modifier.width(220.dp).clickable(interactionSource = src, indication = null, onClick = onClick)) {
        Box(
            Modifier.size(220.dp, 124.dp).clip(RoundedCornerShape(6.dp)).background(C.surface)
                .border(if (focused) 3.dp else 0.dp, if (focused) C.focus else Color.Transparent, RoundedCornerShape(6.dp)),
        ) {
            Text(e.item.title, color = C.dim, fontSize = 12.sp, modifier = Modifier.align(Alignment.Center).padding(6.dp), maxLines = 3)
            if (img != null) AsyncImage(com.faouzi.tv.util.Img.poster(img), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (watched) Text("✓ Vu", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xCC000000)).padding(horizontal = 5.dp, vertical = 1.dp))
            if (progress != null && progress > 0f) ProgressLine(progress, Modifier.align(Alignment.BottomCenter))
        }
        Text(
            if (ep == null) "${e.item.title} · Film" else "${e.item.title} · S${ep.season} É${ep.episodeNum}",
            color = if (focused) C.accent else C.text, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
        )
        val t = ep?.title?.takeIf { it.isNotBlank() && !it.contains(Regex("(?i)S\\d+\\s*E\\d+")) }
        Text(t ?: "", color = C.dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
