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
 * Onglet « Applis » : ouvre YouTube, YouTube Kids, Netflix ou Disney+ installés sur la TV.
 * Retour sur la télécommande depuis YouTube = on revient ici, dans FaouziTV.
 * YouTube interdit sa lecture dans une autre app sur TV : l'app officielle est la seule solution fiable.
 */
@Composable
fun YouTubeTab(nav: Nav, mem: FocusMemory) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 32.dp)) {
        Text("Mes applis", color = C.text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(
            "Choisis une appli et appuie sur OK : elle s'ouvre directement.\n" +
                "La touche Retour te ramène ensuite dans FaouziTV.",
            color = C.text, fontSize = 17.sp,
        )
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            TvButton("▶ YouTube", { Apps.open(context, Apps.YOUTUBE, nav) },
                Modifier.remembered(mem, "app/youtube", initial = true), primary = true)
            TvButton("YouTube Kids", { Apps.open(context, Apps.YOUTUBE_KIDS, nav) }, Modifier.remembered(mem, "app/ytkids"))
            TvButton("Netflix", { Apps.open(context, Apps.NETFLIX, nav) }, Modifier.remembered(mem, "app/netflix"))
            TvButton("Disney+", { Apps.open(context, Apps.DISNEY, nav) }, Modifier.remembered(mem, "app/disney"))
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "Si une appli n'est pas encore installée sur la TV, FaouziTV ouvre sa page dans la boutique d'applications. " +
                "La connexion à Netflix ou Disney+ se fait une seule fois, dans leur appli.",
            color = C.text.copy(alpha = 0.6f), fontSize = 14.sp, modifier = Modifier.width(820.dp),
        )
    }
}

/** Lance une appli installée sur la TV (Fire TV d'abord, puis Android TV / Google TV), sinon sa page dans la boutique. */
object Apps {
    class App(val name: String, val packages: List<String>, val fireStore: String, val playStore: String, val webFallback: String? = null)

    val YOUTUBE = App("YouTube", listOf("com.amazon.firetv.youtube", "com.google.android.youtube.tv", "com.google.android.youtube"),
        "com.amazon.firetv.youtube", "com.google.android.youtube.tv", "https://www.youtube.com")
    val YOUTUBE_KIDS = App("YouTube Kids", listOf("com.amazon.firetv.youtube.kids", "com.google.android.youtube.tvkids", "com.google.android.apps.youtube.kids"),
        "com.amazon.firetv.youtube.kids", "com.google.android.youtube.tvkids")
    val NETFLIX = App("Netflix", listOf("com.netflix.ninja", "com.netflix.mediaclient"), "com.netflix.ninja", "com.netflix.ninja")
    val DISNEY = App("Disney+", listOf("com.disney.disneyplus"), "com.disney.disneyplus", "com.disney.disneyplus")

    fun open(context: Context, app: App, nav: Nav) {
        val pm = context.packageManager
        for (pkg in app.packages) {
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
        app.webFallback?.let {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: Exception) { }
        }
        // Pas installée : page de l'appli dans la boutique (Amazon sur Fire TV, Google Play ailleurs)
        val fire = pm.hasSystemFeature("amazon.hardware.fire_tv") || android.os.Build.MANUFACTURER.equals("Amazon", true)
        val store = if (fire) "amzn://apps/android?p=${app.fireStore}" else "market://details?id=${app.playStore}"
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(store)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            nav.toast = "Installe ${app.name}, puis reviens ici"
        } catch (_: Exception) {
            nav.toast = "${app.name} n'est pas installée sur cette TV"
        }
    }
}
