package com.faouzi.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.faouzi.tv.data.Fennecs
import com.faouzi.tv.data.FennecsData
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/** Drapeau de l'Algérie dessiné (les drapeaux emoji ne s'affichent pas sur toutes les TV). */
@Composable
fun AlgeriaFlag(width: Int = 36) {
    Canvas(Modifier.width(width.dp).height((width * 2 / 3).dp).clip(RoundedCornerShape(3.dp))) {
        val w = size.width; val h = size.height
        drawRect(Color(0xFF006233), Offset.Zero, Size(w / 2, h))
        drawRect(Color.White, Offset(w / 2, 0f), Size(w / 2, h))
        val red = Color(0xFFD21034)
        val c = Offset(w / 2, h / 2)
        val r = h * 0.25f
        drawCircle(red, r, c)
        // Le croissant : on évide le cercle rouge avec la couleur du fond (vert à gauche, blanc à droite)
        val cut = Offset(c.x + r * 0.25f, c.y)
        clipRect(right = w / 2) { drawCircle(Color(0xFF006233), r * 0.8f, cut) }
        clipRect(left = w / 2) { drawCircle(Color.White, r * 0.8f, cut) }
        // Étoile rouge à cinq branches
        val sc = Offset(c.x + r * 0.55f, c.y)
        val outer = r * 0.42f; val inner = outer * 0.4f
        val p = Path()
        for (i in 0 until 10) {
            val rad = if (i % 2 == 0) outer else inner
            val a = Math.toRadians((i * 36.0) - 90.0 + 18.0)
            val x = sc.x + (rad * cos(a)).toFloat(); val y = sc.y + (rad * sin(a)).toFloat()
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        drawPath(p, red)
    }
}

/** Alerte but / passe d'un Fennec, en haut à droite, par-dessus tout (sauf le match regardé). */
@Composable
fun FennecsAlertOverlay() {
    val a = Fennecs.alert ?: return
    LaunchedEffect(a) { delay(9_000); Fennecs.nextAlert() }
    Box(Modifier.fillMaxSize().padding(top = 24.dp, end = 32.dp), contentAlignment = Alignment.TopEnd) {
        Row(
            Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xF01A1A22))
                .border(2.dp, Color(0xFF006233), RoundedCornerShape(12.dp)).padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AlgeriaFlag(42)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(a.title, color = C.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(a.text, color = C.dim, fontSize = 14.sp)
            }
        }
    }
}

@Composable
fun FennecsTab(nav: Nav, mem: FocusMemory) {
    var media by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (media) {
        val mediaFocus = remember { FocusMemory() }
        AlgeriaMediaScreen(nav, mediaFocus) { media = false }
        return
    }
    val scope = rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var busy by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        Fennecs.tabVisible = true
        onDispose { Fennecs.tabVisible = false }
    }
    val cards = Fennecs.cards
    val time = remember(Fennecs.updatedAt) {
        if (Fennecs.updatedAt == 0L) "" else SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(Fennecs.updatedAt))
    }
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 48.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AlgeriaFlag(48)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Fennecs ⚽", color = C.text, fontSize = 26.sp, fontWeight = FontWeight.Black)
                    Text(
                        "Les joueurs algériens d'hier et d'aujourd'hui : buts, passes décisives et notes" +
                            if (time.isNotEmpty()) "  ·  à jour à $time" else "",
                        color = C.dim, fontSize = 14.sp,
                    )
                }
                TvButton(if (busy) "…" else "Actualiser", {
                    if (!busy) {
                        busy = true
                        scope.launch { try { Fennecs.refresh() } catch (_: Exception) { }; busy = false }
                    }
                }, Modifier.remembered(mem, "refresh", initial = true))
            }
        }
        item {
            TvButton("Découvrir l’Algérie · vidéos et documentaires", { media = true },
                Modifier.remembered(mem, "fennecs-algerie"))
        }
        item {
            TvButton("Tester une notification Fire TV", {
                com.faouzi.tv.data.FennecsDemoJob.open(ctx)
            }, Modifier.remembered(mem, "fennecs-notif-test"))
        }
        item {
            TvButton("Suivre les Fennecs automatiquement", {
                com.faouzi.tv.data.FennecsFixtureJob.open(ctx)
            }, Modifier.remembered(mem, "fennecs-notif-live"))
        }
        if (Fennecs.status.isNotEmpty()) item {
            Text(Fennecs.status, color = C.dim, fontSize = 16.sp, modifier = Modifier.padding(vertical = 20.dp))
        }
        items(cards, key = { it.match.id }) { card -> MatchCard(card, Modifier.remembered(mem, "m:" + card.match.id)) }
        item {
            Text(
                "Note estimée par FaouziTV à partir des stats du match (buts, passes, tirs, arrêts, cartons, résultat) : " +
                    "la source gratuite ne donne pas de note officielle. Pas d'alerte pour le match que tu regardes.",
                color = C.dim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
            )
        }
    }
}

@Composable
private fun MatchCard(card: Fennecs.Card, modifier: Modifier) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val m = card.match
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).background(if (focused) Color(0xFF1F1F29) else C.surface)
            .border(2.dp, if (focused) C.accent else Color.Transparent, shape)
            .clickable(interactionSource = src, indication = null) { }
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val (label, color) = when (m.state) {
                "in" -> "EN DIRECT ${m.detail}" to Color(0xFFE50914)
                "post" -> "Terminé" to C.dim
                else -> m.detail to C.dim
            }
            Text(label, color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(10.dp))
            Text(m.leagueName, color = C.dim, fontSize = 13.sp)
        }
        Spacer(Modifier.height(4.dp))
        if (card.hidden) {
            Text("${m.home} – ${m.away}", color = C.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("🙈 Tu regardes ce match : score et actions cachés pour ne pas te spoiler", color = C.dim, fontSize = 15.sp)
            return@Column
        }
        Text("${m.home}  ${m.score.ifEmpty { "-" }}  ${m.away}", color = C.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        val s = card.summary ?: return@Column
        for (a in s.actions) {
            Text(
                (if (a.assist) "🅰️ Passe décisive : " else "⚽ But : ") + a.player + (if (a.penalty) " (penalty)" else "") + "  " + a.minute,
                color = C.text, fontSize = 15.sp,
            )
        }
        Spacer(Modifier.height(4.dp))
        for (l in s.lines) {
            val mine = if (l.home) m.homeScore else m.awayScore
            val other = if (l.home) m.awayScore else m.homeScore
            val rating = if (m.state == "post") FennecsData.rating(l, mine, other) else null
            val bits = buildList {
                add(if (!l.played) "temps de jeu non confirmé" else if (l.starter) "titulaire selon la fiche" else "a joué")
                if (l.goals > 0) add("⚽ ${l.goals}")
                if (l.assists > 0) add("🅰️ ${l.assists}")
                if (l.shots > 0) add("${l.shots} tir${if (l.shots > 1) "s" else ""} (${l.shotsOnTarget} cadré${if (l.shotsOnTarget > 1) "s" else ""})")
                if (l.saves > 0) add("${l.saves} arrêt${if (l.saves > 1) "s" else ""}")
                if (l.yellow > 0) add("🟨")
                if (l.red > 0) add("🟥")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(l.player, color = C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(10.dp))
                Text(bits.joinToString("  ·  "), color = C.dim, fontSize = 14.sp, modifier = Modifier.weight(1f))
                if (rating != null) {
                    val bg = when {
                        rating >= 8.0 -> Color(0xFF1E8E3E)
                        rating >= 7.0 -> Color(0xFF5BA34A)
                        rating >= 6.0 -> Color(0xFFE0A100)
                        else -> Color(0xFFD93025)
                    }
                    Box(Modifier.clip(RoundedCornerShape(6.dp)).background(bg).padding(horizontal = 8.dp, vertical = 2.dp)) {
                        Text(String.format(Locale.FRANCE, "Est. %.1f", rating), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
