package com.faouzi.tv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun GamesTab(nav: Nav, mem: FocusMemory) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 25.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Jeux", color = C.text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("Avec Salon TV à jour, accès direct au menu Jeux. Sinon : choisis « Jeux » dans Salon TV.", color = C.dim, fontSize = 14.sp)
        TvButton("Ouvrir les jeux de Salon TV", { Apps.openSalon(context, nav) }, Modifier.remembered(mem, "open-salon", initial = true))
        Text("À deux", color = C.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text("Échecs · Puissance 4 · Dames · Reversi · Bataille navale · Morpion · Le Loup et les brebis",
            color = C.dim, fontSize = 15.sp)
        Text("En solo", color = C.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text("Quiz culture générale et Géo · Mots mêlés · Labyrinthe · Paires · Taquin · Éteins les cases · 2048 · Pousse-caisses · Démineur · Solitaire à pions",
            color = C.dim, fontSize = 15.sp)
    }
}
