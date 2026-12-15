package com.faouzi.tv.ui

import android.view.KeyEvent as AKeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.faouzi.tv.FaouziApp
import com.faouzi.tv.data.EpgEntry
import com.faouzi.tv.data.LiveChannel
import com.faouzi.tv.player.Players
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** « Aujourd'hui », « Hier » ou « lundi 14 décembre ». */
private fun dayLabel(ms: Long): String {
    val cal = java.util.Calendar.getInstance()
    fun dayIndex(t: Long): Long { cal.timeInMillis = t; return (t + cal.get(java.util.Calendar.ZONE_OFFSET) + cal.get(java.util.Calendar.DST_OFFSET)) / 86_400_000L }
    return when (dayIndex(System.currentTimeMillis()) - dayIndex(ms)) {
        0L -> "Aujourd'hui"
        1L -> "Hier"
        else -> java.text.SimpleDateFormat("EEEE d MMMM", java.util.Locale.FRANCE).format(java.util.Date(ms))
    }
}

/**
 * Onglet Replay : les émissions déjà passées que le fournisseur garde (quelques jours), rangées par genre de chaîne
 * (TNT, Info, Sport, Cinéma…). Genre | chaîne | émissions (de la plus récente à la plus ancienne). OK = regarder.
 */
@Composable
fun ReplayTab(nav: Nav, mem: FocusMemory) {
    val app = FaouziApp.instance
    val ver = app.catalog.version
    val rev = app.store.revision
    var groups by remember { mutableStateOf<List<Pair<String, List<LiveChannel>>>?>(null) }
    LaunchedEffect(ver, rev) {
        groups = withContext(Dispatchers.Default) { app.catalog.replayGroups(app.catalog.replayChannels()) }
    }
    val gs = groups
    if (gs == null) {
        Text("Chargement du replay…", color = C.dim, fontSize = 15.sp, modifier = Modifier.padding(48.dp)); return
    }
    if (gs.isEmpty()) {
        Column(Modifier.padding(48.dp)) {
            Text("Pas de replay", color = C.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(
                "Ton abonnement n'indique aucune chaîne française avec replay. Si le fournisseur en ajoute, elles apparaîtront ici " +
                    "après « Rafraîchir la liste » (Réglages).",
                color = C.dim, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp),
            )
        }
        return
    }
    var groupName by rememberSaveable { mutableStateOf(gs.first().first) }
    val channels = gs.firstOrNull { it.first == groupName }?.second ?: gs.first().second
    var chId by rememberSaveable { mutableIntStateOf(channels.first().id) }
    val ch = channels.firstOrNull { it.id == chId } ?: channels.first()
    var shows by remember { mutableStateOf<List<EpgEntry>?>(null) }
    LaunchedEffect(ch.id) {
        shows = null
        delay(250) // on attend que la sélection s'arrête sur une chaîne
        shows = app.catalog.archive(ch)
    }

    Row(Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, bottom = 12.dp, top = 4.dp)) {
        LazyColumn(Modifier.width(220.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item { Text("Replay", color = C.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp, bottom = 6.dp)) }
            items(gs, key = { it.first }) { (name, list) ->
                ListRow(
                    "$name  (${list.size})", selected = name == groupName,
                    modifier = Modifier.remembered(mem, "rg/$name", initial = name == gs.first().first),
                    onFocus = { if (groupName != name) { groupName = name; chId = list.first().id } },
                    onClick = {},
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        LazyColumn(Modifier.width(310.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(channels, key = { it.key }) { c ->
                ChannelRow(
                    c, playing = c.id == ch.id, fav = app.store.isFavorite(c.key),
                    now = "Replay ${c.archiveDays} jour${if (c.archiveDays > 1) "s" else ""}",
                    num = app.catalog.tntOf(c) ?: c.num,
                    modifier = Modifier.remembered(mem, "rc/${c.key}"),
                    onFocus = { chId = c.id },
                    onClick = {},
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Text(ch.name, color = C.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(start = 8.dp, bottom = 6.dp))
            val list = shows
            when {
                list == null -> Text("Chargement des émissions…", color = C.dim, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
                list.isEmpty() -> Text("Pas d'émission en replay sur cette chaîne pour le moment.", color = C.dim, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    var lastDay = ""
                    list.forEach { e ->
                        val day = dayLabel(e.start)
                        if (day != lastDay) {
                            lastDay = day
                            item(key = "d/$day") { Text(day.replaceFirstChar { it.uppercase() }, color = C.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 2.dp)) }
                        }
                        item(key = "e/${e.start}") {
                            ListRow(
                                "${clock(e.start)}–${clock(e.end)}   ${e.title}", selected = false,
                                modifier = Modifier.remembered(mem, "re/${ch.id}/${e.start}"),
                                onFocus = {},
                                onClick = {
                                    val url = app.catalog.replayUrl(ch, e)
                                    if (url == null) nav.toast = "Replay indisponible"
                                    else nav.push(Screen.Replay(ch.name, e.title, url, e.end - e.start))
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Lecture d'une émission en replay : OK / ⏯ = pause, ← → = reculer / avancer de 30 s (⏪ ⏩ : 5 min), Retour = quitter. */
@Composable
fun ReplayPlayerScreen(s: Screen.Replay, nav: Nav) {
    val context = LocalContext.current
    val player = remember { Players.create(context, live = false) }
    var bar by remember { mutableIntStateOf(1) }
    var barVisible by remember { mutableStateOf(true) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(s.durationMs) }
    var playing by remember { mutableStateOf(true) }
    var buffering by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val fr = remember { FocusRequester() }

    DisposableEffect(Unit) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY && player.duration > 0) duration = player.duration
                if (state == Player.STATE_ENDED) nav.pop()
            }
            override fun onPlayerError(e: androidx.media3.common.PlaybackException) {
                error = "Ce replay ne se lit pas (le fournisseur ne l'a peut-être plus)."
            }
        }
        player.addListener(listener)
        player.setMediaItem(MediaItem.fromUri(s.url))
        player.prepare()
        player.playWhenReady = true
        onDispose { player.removeListener(listener); player.release() }
    }
    LaunchedEffect(Unit) { delay(50); try { fr.requestFocus() } catch (_: Exception) { } }
    LaunchedEffect(Unit) { while (true) { position = player.currentPosition; delay(500) } }
    LaunchedEffect(bar) { barVisible = true; delay(4000); barVisible = false }

    fun seek(deltaMs: Long) {
        val max = if (duration > 0) duration else Long.MAX_VALUE
        player.seekTo((player.currentPosition + deltaMs).coerceIn(0L, max))
        bar++
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).focusRequester(fr)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.nativeKeyEvent.keyCode) {
                    AKeyEvent.KEYCODE_DPAD_CENTER, AKeyEvent.KEYCODE_ENTER, AKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                    AKeyEvent.KEYCODE_MEDIA_PLAY, AKeyEvent.KEYCODE_MEDIA_PAUSE -> {
                        player.playWhenReady = !player.playWhenReady; bar++; true
                    }
                    AKeyEvent.KEYCODE_DPAD_LEFT -> { seek(-30_000L); true }
                    AKeyEvent.KEYCODE_DPAD_RIGHT -> { seek(30_000L); true }
                    AKeyEvent.KEYCODE_MEDIA_REWIND -> { seek(-5 * 60_000L); true }
                    AKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { seek(5 * 60_000L); true }
                    AKeyEvent.KEYCODE_DPAD_UP, AKeyEvent.KEYCODE_DPAD_DOWN, AKeyEvent.KEYCODE_MENU -> { bar++; true }
                    else -> false
                }
            }
            .focusable(),
    ) {
        VideoSurface(player, Modifier.fillMaxSize())
        error?.let {
            Text(it, color = C.text, fontSize = 18.sp, modifier = Modifier.align(Alignment.Center).background(Color(0xCC000000), RoundedCornerShape(8.dp)).padding(20.dp))
        }
        if (buffering && error == null) Text("Chargement…", color = C.text, fontSize = 16.sp, modifier = Modifier.align(Alignment.TopEnd).padding(24.dp))
        if (barVisible || !playing) {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEE000000))))
                    .padding(horizontal = 48.dp, vertical = 24.dp),
            ) {
                Text("Replay · ${s.channel}", color = C.dim, fontSize = 13.sp)
                Text(s.title, color = C.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                ProgressLine(if (duration > 0) position.toFloat() / duration else 0f, Modifier.padding(top = 10.dp))
                Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Text((if (playing) "" else "❚❚  ") + hms(position), color = C.text, fontSize = 13.sp)
                    Spacer(Modifier.weight(1f))
                    Text(if (duration > 0) hms(duration) else "", color = C.dim, fontSize = 13.sp)
                }
                Text("OK : pause   ← → : 30 s   ⏪ ⏩ : 5 min   Retour : quitter", color = C.dim, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

private fun hms(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}
