package com.faouzi.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.faouzi.tv.FaouziApp
import com.faouzi.tv.data.EpgEntry
import com.faouzi.tv.data.LiveChannel
import com.faouzi.tv.util.GuideWindow

/**
 * Grille des programmes : une ligne par chaîne, les émissions de la demi-heure en cours aux 3 heures suivantes,
 * en cases dont la largeur suit la durée. ↑ ↓ ← → pour se déplacer, OK = regarder la chaîne (si l'émission a commencé).
 */
@Composable
fun GuideScreen(s: Screen.Guide, nav: Nav) {
    val app = FaouziApp.instance
    val channels = remember(app.catalog.version) { app.catalog.channelsOf(s.group).distinctBy { it.key } }
    val window = remember { GuideWindow.of(System.currentTimeMillis()) }
    val rowH = 54.dp
    val chW = 230.dp

    Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 20.dp)) {
        Text("Grille des programmes", color = C.text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("↑ ↓ ← → pour se déplacer, OK pour regarder la chaîne", color = C.dim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val gridW = maxWidth - chW
            fun x(ms: Long): Dp = gridW * window.fraction(ms)
            // Repères de temps (toutes les 30 min) et trait rouge pour « maintenant »
            Row(Modifier.fillMaxWidth().height(22.dp)) {
                Spacer(Modifier.width(chW))
                Box(Modifier.width(gridW).fillMaxHeight()) {
                    window.marks().forEach { t ->
                        Text(clock(t), color = C.dim, fontSize = 12.sp, modifier = Modifier.offset(x = x(t)).padding(start = 4.dp))
                    }
                }
            }
            LazyColumn(Modifier.fillMaxSize().padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                items(channels, key = { it.key }) { ch ->
                    GuideRow(ch, window, rowH, chW, gridW, ::x, first = ch.key == channels.firstOrNull()?.key, mem = s.focus) {
                        app.live.play(ch)
                        nav.push(Screen.LiveFull(s.group))
                    }
                }
            }
            Box(Modifier.offset(x = chW + x(System.currentTimeMillis())).width(2.dp).fillMaxHeight().padding(top = 22.dp).background(Color(0xFFE53935)))
        }
    }
}

@Composable
private fun GuideRow(
    ch: LiveChannel, window: GuideWindow, rowH: Dp, chW: Dp, gridW: Dp, x: (Long) -> Dp,
    first: Boolean, mem: FocusMemory, onWatch: () -> Unit,
) {
    val app = FaouziApp.instance
    var epg by remember { mutableStateOf(app.catalog.cachedEpg(ch.id) ?: emptyList()) }
    LaunchedEffect(ch.id) { epg = app.catalog.displayEpg(ch) }
    val shows = remember(epg) { window.visible(epg) }
    val now = System.currentTimeMillis()
    Row(Modifier.fillMaxWidth().height(rowH), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.width(chW).fillMaxHeight().padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            val num = app.catalog.tntOf(ch) ?: ch.num
            Text(if (num > 0) num.toString() else "", color = C.dim, fontSize = 12.sp, modifier = Modifier.width(30.dp))
            Box(Modifier.size(48.dp, 30.dp), contentAlignment = Alignment.Center) {
                if (ch.icon != null) AsyncImage(ch.icon, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(8.dp))
            Text(ch.name, color = C.text, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.width(gridW).fillMaxHeight()) {
            if (shows.isEmpty()) {
                GuideCell("Pas de guide", "OK pour regarder", false,
                    Modifier.width(gridW).remembered(mem, "gd/${ch.id}/none", initial = first), onWatch)
            }
            shows.forEach { e ->
                val left = x(maxOf(e.start, window.start))
                val w = (x(minOf(e.end, window.end)) - left).coerceAtLeast(24.dp)
                val onAir = e.start <= now && e.end > now
                GuideCell(
                    e.title, if (onAir) "En cours · jusqu'à ${clock(e.end)}" else "${clock(e.start)}–${clock(e.end)}", onAir,
                    Modifier.offset(x = left).width(w).remembered(mem, "gd/${ch.id}/${e.start}", initial = first && onAir),
                ) {
                    if (e.start <= System.currentTimeMillis()) onWatch()
                    else Nav.current?.toast = "« ${e.title} » commence à ${clock(e.start)}"
                }
            }
        }
    }
}

/** Une case de la grille des programmes (largeur = durée). */
@Composable
private fun GuideCell(text: String, sub: String, live: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    Column(
        modifier.fillMaxHeight().padding(end = 2.dp).clip(RoundedCornerShape(4.dp))
            .background(if (focused) C.focus else if (live) C.surface2 else C.surface)
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(text, color = if (focused) Color.Black else C.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, color = if (focused) Color.DarkGray else C.dim, fontSize = 11.sp, maxLines = 1)
    }
}
