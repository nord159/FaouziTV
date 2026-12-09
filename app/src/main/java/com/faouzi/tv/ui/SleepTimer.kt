package com.faouzi.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.faouzi.tv.FaouziApp
import kotlinx.coroutines.delay

/** Minuterie de mise en veille : FaouziTV s'arrête toute seule après le temps choisi (Réglages). */
object SleepTimer {
    val choices = listOf(0, 30, 60, 90, 120)
    var minutes by mutableIntStateOf(0)
        private set
    /** Heure d'arrêt (ms), 0 = pas de minuterie. */
    var endAt by mutableLongStateOf(0L)
        private set

    /** Passe au choix suivant : arrêt, 30, 60, 90, 120 min. */
    fun next() {
        val i = (choices.indexOf(minutes) + 1) % choices.size
        set(choices[i])
    }

    fun set(min: Int) {
        minutes = min
        endAt = if (min == 0) 0L else System.currentTimeMillis() + min * 60_000L
    }

    fun label(): String {
        if (endAt == 0L) return "Désactivée"
        val left = ((endAt - System.currentTimeMillis()) / 60_000L).coerceAtLeast(0)
        return "Arrêt dans $left min (choix : $minutes min)"
    }
}

/** Compte à rebours de 60 s avant l'arrêt, avec « Continuer » pour repartir pour le même temps. */
@Composable
fun SleepTimerOverlay() {
    val end = SleepTimer.endAt
    if (end == 0L) return
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(end) {
        while (true) { now = System.currentTimeMillis(); delay(1000) }
    }
    val left = ((end - now) / 1000).toInt()
    if (left > 60) return
    val context = LocalContext.current
    if (left <= 0) {
        LaunchedEffect(Unit) {
            SleepTimer.set(0)
            FaouziApp.instance.live.stop()
            (context as? android.app.Activity)?.finish()
        }
        return
    }
    val fr = remember { FocusRequester() }
    androidx.activity.compose.BackHandler { SleepTimer.set(SleepTimer.minutes) }
    Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(520.dp).clip(RoundedCornerShape(12.dp)).background(C.surface).padding(28.dp).focusTrap(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("😴 FaouziTV s'arrête dans $left s", color = C.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text("Minuterie de mise en veille", color = C.dim, fontSize = 15.sp)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton("Continuer (${SleepTimer.minutes} min de plus)", { SleepTimer.set(SleepTimer.minutes) }, Modifier.focusRequester(fr), primary = true)
                TvButton("Arrêter la minuterie", { SleepTimer.set(0) })
            }
        }
    }
    LaunchedEffect(Unit) { delay(80); try { fr.requestFocus() } catch (_: Exception) { } }
}
