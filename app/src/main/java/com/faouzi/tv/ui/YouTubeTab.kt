package com.faouzi.tv.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Onglet YouTube : ouvre l'application YouTube officielle de la TV (Fire TV ou Android TV).
 * Retour sur la télécommande depuis YouTube = on revient ici, dans FaouziTV.
 * YouTube interdit sa lecture dans une autre app sur TV : l'app officielle est la seule solution fiable.
 */
@Composable
fun YouTubeTab(nav: Nav, mem: FocusMemory) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 32.dp)) {
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFFFF0000)).padding(horizontal = 22.dp, vertical = 10.dp)
        ) {
            Text("▶  YouTube", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "Regarde YouTube sans quitter ta télécommande. Appuie sur OK pour ouvrir YouTube ;\n" +
                "la touche Retour te ramène ensuite dans FaouziTV.",
            color = C.text, fontSize = 17.sp,
        )
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            TvButton("Ouvrir YouTube", { YouTube.open(context, kids = false, nav) },
                Modifier.remembered(mem, "yt/open", initial = true), primary = true)
            TvButton("YouTube Kids", { YouTube.open(context, kids = true, nav) },
                Modifier.remembered(mem, "yt/kids"))
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "Si YouTube n'est pas encore installé sur la TV, FaouziTV ouvre sa page dans la boutique d'applications.",
            color = C.text.copy(alpha = 0.6f), fontSize = 14.sp, modifier = Modifier.width(820.dp),
        )
    }
}

object YouTube {
    // Fire TV d'abord, puis Android TV / Google TV, puis la version téléphone en dernier recours
    private val MAIN = listOf("com.amazon.firetv.youtube", "com.google.android.youtube.tv", "com.google.android.youtube")
    private val KIDS = listOf("com.amazon.firetv.youtube.kids", "com.google.android.youtube.tvkids", "com.google.android.apps.youtube.kids")

    fun open(context: Context, kids: Boolean, nav: Nav) {
        val pm = context.packageManager
        for (pkg in if (kids) KIDS else MAIN) {
            val intent = try {
                pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
            } catch (_: Exception) { null }
            if (intent != null) {
                try {
                    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    return
                } catch (_: Exception) { }
            }
        }
        // Sinon : toute app capable d'ouvrir un lien YouTube
        if (!kids) try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: Exception) { }
        // Pas installé : page de l'app dans la boutique (Amazon sur Fire TV, Google Play ailleurs)
        val fire = pm.hasSystemFeature("amazon.hardware.fire_tv") || android.os.Build.MANUFACTURER.equals("Amazon", true)
        val store = when {
            fire -> "amzn://apps/android?p=" + (if (kids) KIDS[0] else MAIN[0])
            else -> "market://details?id=" + (if (kids) KIDS[1] else MAIN[1])
        }
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(store)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            nav.toast = "Installe ${if (kids) "YouTube Kids" else "YouTube"}, puis reviens ici"
        } catch (_: Exception) {
            nav.toast = "${if (kids) "YouTube Kids" else "YouTube"} n'est pas installé sur cette TV"
        }
    }
}
