package com.faouzi.tv.ui

import android.content.Context
import android.content.Intent
import android.net.Uri

/** Lance une appli installée sur la TV (Fire TV d'abord, puis Android TV / Google TV), sinon sa page dans la boutique. */
object Apps {
    class App(val name: String, val packages: List<String>, val fireStore: String, val playStore: String, val webFallback: String? = null)

    private val SMART_TUBE = listOf("org.smarttube.stable", "org.smarttube.beta",
        "com.teamsmart.videomanager.tv", "com.liskovsoft.smarttubetv.beta", "com.liskovsoft.smarttubetv")
    val YOUTUBE = App("YouTube", SMART_TUBE + listOf("com.amazon.firetv.youtube",
        "com.google.android.youtube.tv", "com.google.android.youtube"),
        "com.amazon.firetv.youtube", "com.google.android.youtube.tv", "https://www.youtube.com")
    val YOUTUBE_KIDS = App("YouTube Kids", listOf("com.amazon.firetv.youtube.kids", "com.google.android.youtube.tvkids", "com.google.android.apps.youtube.kids"),
        "com.amazon.firetv.youtube.kids", "com.google.android.youtube.tvkids")
    val NETFLIX = App("Netflix", listOf("com.netflix.ninja", "com.netflix.mediaclient"), "com.netflix.ninja", "com.netflix.ninja")
    val DEEZER = App("Deezer", listOf("deezer.android.tv", "deezer.android.app"), "deezer.android.tv", "deezer.android.tv")
    val DISNEY = App("Disney+", listOf("com.disney.disneyplus"), "com.disney.disneyplus", "com.disney.disneyplus")

    // ---------- Lecteur de secours du Direct (VLC, MX Player, mpv) ----------
    private val EXTERNAL_PLAYERS = listOf(
        "org.videolan.vlc" to "VLC", "com.mxtech.videoplayer.pro" to "MX Player", "com.mxtech.videoplayer.ad" to "MX Player", "is.xyz.mpv" to "mpv",
    )

    /** Lecteur de secours installé (paquet, nom), ou null. */
    fun externalPlayer(context: Context): Pair<String, String>? {
        val pm = context.packageManager
        return EXTERNAL_PLAYERS.firstOrNull { (pkg, _) ->
            try { pm.getPackageInfo(pkg, 0); true } catch (_: Exception) { false }
        }
    }

    /** Ouvre un flux dans le lecteur de secours. Retourne le nom du lecteur, ou null s'il n'y en a pas / s'il refuse. */
    fun playExternally(context: Context, url: String, title: String): String? {
        val (pkg, name) = externalPlayer(context) ?: return null
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(url), "video/*").setPackage(pkg)
            .putExtra("title", title)
        return if (launch(context, intent)) name else null
    }

    /** Paquet de l'appli installé sur la TV (le premier de la liste qui se lance), ou null. */
    fun installed(context: Context, app: App): String? {
        val pm = context.packageManager
        return app.packages.firstOrNull { pkg ->
            try { (pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)) != null } catch (_: Exception) { false }
        }
    }

    /** Vrai logo de l'appli installée (bannière TV si elle existe, sinon son icône), ou null si elle n'est pas installée. */
    fun logo(context: Context, app: App): android.graphics.Bitmap? {
        val pkg = installed(context, app) ?: return null
        val pm = context.packageManager
        return try {
            val banner = try { pm.getApplicationBanner(pkg) } catch (_: Exception) { null }
            val d = banner ?: pm.getApplicationIcon(pkg)
            val w = if (banner != null) 320 else 144
            val h = if (banner != null) 180 else 144
            val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bmp)
            d.setBounds(0, 0, w, h)
            d.draw(canvas)
            bmp
        } catch (_: Throwable) { null }
    }

    private fun launchIntent(context: Context, pkg: String): Intent? = try {
        context.packageManager.getLeanbackLaunchIntentForPackage(pkg)
            ?: context.packageManager.getLaunchIntentForPackage(pkg)
    } catch (_: Exception) { null }

    private fun launch(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: android.content.ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    /** null : aucun SmartTube lançable détecté. Sinon, ne jamais basculer en silence vers YouTube officiel. */
    private fun openSmartTube(context: Context, video: Uri? = null): Boolean? {
        var found = false
        for (pkg in SMART_TUBE) {
            val main = launchIntent(context, pkg) ?: continue
            found = true
            val target = video?.let { Intent(Intent.ACTION_VIEW, it).setPackage(pkg) } ?: main
            if (launch(context, target)) return true
        }
        return if (found) false else null
    }

    fun openYouTubeVideo(context: Context, id: String, nav: Nav) {
        if (!id.matches(Regex("[A-Za-z0-9_-]{11}"))) {
            nav.toast = "Le lien de la bande-annonce est invalide."
            return
        }
        val url = Uri.Builder().scheme("https").authority("www.youtube.com").path("/watch")
            .appendQueryParameter("v", id).build()
        val preferred = openSmartTube(context, url)
        if (preferred != null) {
            if (!preferred) nav.toast = "SmartTube n’a pas pu ouvrir cette bande-annonce."
            return
        }
        if (launch(context, Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:$id")))) return
        if (launch(context, Intent(Intent.ACTION_VIEW, url))) return
        nav.toast = "Aucune appli ne peut ouvrir cette bande-annonce."
    }

    /** Lien local : pas de boutique, téléchargement ni installation automatique. */
    fun openSalon(context: Context, nav: Nav) {
        try {
            val pm = context.packageManager
            val pkg = "fr.nordine.salontv"
            val intent = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                context.startActivity(intent.putExtra("fr.nordine.salontv.OPEN_GAMES", true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                return
            }
        } catch (_: RuntimeException) { }
        nav.toast = "Salon TV n’est pas disponible sur cette Fire Stick."
    }

    fun open(context: Context, app: App, nav: Nav) {
        if (app === YOUTUBE) {
            val preferred = openSmartTube(context)
            if (preferred != null) {
                if (!preferred) nav.toast = "Impossible d’ouvrir SmartTube sur cette TV."
                return
            }
        }
        val pm = context.packageManager
        val candidates = if (app === YOUTUBE) app.packages.filterNot { it in SMART_TUBE } else app.packages
        for (pkg in candidates) {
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
