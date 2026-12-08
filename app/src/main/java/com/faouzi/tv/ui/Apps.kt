package com.faouzi.tv.ui

import android.content.Context
import android.content.Intent
import android.net.Uri

/** Lance une appli installée sur la TV (Fire TV d'abord, puis Android TV / Google TV), sinon sa page dans la boutique. */
object Apps {
    class App(val name: String, val packages: List<String>, val fireStore: String, val playStore: String, val webFallback: String? = null)

    // SmartTube d'abord (déjà installé chez NORDINE : YouTube sans pub, avec son compte), sinon l'appli officielle
    val YOUTUBE = App("YouTube", listOf("com.teamsmart.videomanager.tv", "com.liskovsoft.smarttubetv.beta", "com.liskovsoft.smarttubetv", "com.amazon.firetv.youtube", "com.google.android.youtube.tv", "com.google.android.youtube"),
        "com.amazon.firetv.youtube", "com.google.android.youtube.tv", "https://www.youtube.com")
    val YOUTUBE_KIDS = App("YouTube Kids", listOf("com.amazon.firetv.youtube.kids", "com.google.android.youtube.tvkids", "com.google.android.apps.youtube.kids"),
        "com.amazon.firetv.youtube.kids", "com.google.android.youtube.tvkids")
    val NETFLIX = App("Netflix", listOf("com.netflix.ninja", "com.netflix.mediaclient"), "com.netflix.ninja", "com.netflix.ninja")
    val DEEZER = App("Deezer", listOf("deezer.android.tv", "deezer.android.app"), "deezer.android.tv", "deezer.android.tv")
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
