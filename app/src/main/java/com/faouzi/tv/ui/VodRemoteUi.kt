package com.faouzi.tv.ui

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.faouzi.tv.FaouziApp
import com.faouzi.tv.data.ContentType
import com.faouzi.tv.data.VodItem
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import fr.nordine.vodremote.VodRemoteServer
import fr.nordine.vodremote.Wire
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/** The only TV bridge: allowlisted activity actions, never broadcast or privileged input. */
internal class VodRemoteUi(private val activity: MainActivity, private val nav: Nav) {
    private val ui = Handler(Looper.getMainLooper())
    private var generation = 0
    private var visible = false
    private var remote: VodRemoteServer? = null
    private var dialog: AlertDialog? = null

    fun onStart() { visible = true }
    fun close() {
        visible = false
        stop()
    }
    private fun stop() {
        generation++
        val old = remote
        remote = null
        dialog?.dismiss()
        dialog = null
        if (old != null) Thread({ old.close() }, "VodRemote-close").start()
    }

    private fun <T> onMain(gen: Int, fallback: T, action: () -> T): T {
        val task = FutureTask<T> { if (visible && remote != null && gen == generation) action() else fallback }
        ui.post(task)
        return try { task.get(2, TimeUnit.SECONDS) } catch (_: Exception) { task.cancel(false); fallback }
    }
    private fun allowed(item: VodItem): Boolean {
        val app = FaouziApp.instance
        val c = app.catalog.categoryOf(item) ?: return false
        // Honor settings and fail closed for labelled adult/uncategorized content.
        if (app.store.isHidden(c) || c.lang !in app.store.effectiveLanguages()) return false
        val category = c.name.lowercase()
        return !ADULT.containsMatchIn(category)
    }
    private fun backend(gen: Int) = object : Wire.Backend {
        override fun query(type: String, search: String) = onMain(gen, emptyList<Wire.Title>()) {
            val cat = FaouziApp.instance.catalog
            if (!cat.vodReady) return@onMain emptyList()
            val movies = type == "MOVIES"
            val matches = if (search.isBlank()) cat.recentlyAdded(if (movies) ContentType.MOVIE else ContentType.SERIES,60)
                else cat.search(search, 60).let { if (movies) it.second else it.third }
            matches.asSequence().filter(::allowed).take(Wire.MAX).map { Wire.Title(type,it.id,it.title,it.yearInt) }.toList()
        }
        override fun open(type: String,id: Int) = onMain(gen, false) {
            val cat = FaouziApp.instance.catalog
            if (!cat.vodReady || !usable()) return@onMain false
            val movie = type == "MOVIES"
            val item = if (movie) cat.movie(id) else cat.seriesItem(id)
            if (item == null || !allowed(item) || !canSendTitle(item,titleType = type)) return@onMain false
            nav.push(if (movie) Screen.MovieDetail(id) else Screen.SeriesDetail(id))
            true
        }
        override fun tab(name: String) = onMain(gen, false) {
            val id = when (name) {
                "HOME" -> Screen.TAB_HOME; "MOVIES" -> Screen.TAB_MOVIES; "SERIES" -> Screen.TAB_SERIES
                "KIDS" -> Screen.TAB_KIDS; "MANGA" -> Screen.TAB_MANGA; "GAMES" -> Screen.TAB_GAMES
                "MYLIST" -> Screen.TAB_MYLIST; "LIVE" -> Screen.TAB_LIVE; "MARVEL" -> Screen.TAB_MARVEL
                "DRAGON" -> Screen.TAB_DRAGON; "ONEPIECE" -> Screen.TAB_ONE_PIECE
                else -> return@onMain false
            }
            if (!usable()) return@onMain false
            nav.reset(Screen.Main(id))
            true
        }
        override fun key(name: String) = onMain(gen, false) {
            if (!usable()) return@onMain false
            if (name == "BACK") return@onMain nav.pop()
            val key = when (name) {
                "UP" -> KeyEvent.KEYCODE_DPAD_UP; "DOWN" -> KeyEvent.KEYCODE_DPAD_DOWN
                "LEFT" -> KeyEvent.KEYCODE_DPAD_LEFT; "RIGHT" -> KeyEvent.KEYCODE_DPAD_RIGHT
                "OK" -> KeyEvent.KEYCODE_DPAD_CENTER
                else -> return@onMain false
            }
            val view = activity.window.decorView
            // Send only to this activity's view tree and only on user-approved UI screens.
            val pick = view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
            view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key)) || pick
        }
        override fun app(name: String) = onMain(gen, false) {
            if (!usable()) return@onMain false
            val pkgs = when (name) {
                "NETFLIX" -> listOf("com.netflix.ninja","com.netflix.mediaclient")
                "SMARTTUBE" -> listOf("org.smarttube.stable","org.smarttube.beta",
                    "com.teamsmart.videomanager.tv","com.liskovsoft.smarttubetv.beta","com.liskovsoft.smarttubetv")
                else -> return@onMain false
            }
            val pm = activity.packageManager
            val intent = pkgs.firstNotNullOfOrNull { pkg ->
                pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
            } ?: return@onMain false
            // Ack before leaving FaouziTV; report a later platform launch refusal locally.
            ui.postDelayed({
                if (visible && remote != null && gen == generation && usable()) try {
                    activity.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: RuntimeException) { nav.toast = "Le raccourci n’a pas pu être ouvert." }
            }, 250)
            true
        }
    }
    private fun canSendTitle(item: VodItem,titleType: String): Boolean =
        Wire.Title(titleType,item.id,item.title,item.yearInt).safe()
    private fun usable(): Boolean {
        val top = nav.top
        return dialog == null && ((top is Screen.Main && top.tab != Screen.TAB_SETTINGS) || top is Screen.BrowseGrid ||
            top is Screen.CategoryGrid || top is Screen.AllCategories || top is Screen.MovieDetail ||
            top is Screen.SeriesDetail || top is Screen.LiveFull || top is Screen.Player)
    }


    fun show() {
        if (Build.VERSION.SDK_INT < 24) { nav.toast = "Cette version de Fire OS n’est pas compatible."; return }
        if (remote != null) {
            AlertDialog.Builder(activity).setTitle("Télécommande VODTV")
                .setMessage("Arrêter la session et désassocier le téléphone ?")
                .setNegativeButton("Garder",null)
                .setPositiveButton("Arrêter") { _,_ -> stop() }.show()
            return
        }
        val gen = ++generation
        nav.toast = "Préparation du QR…"
        Thread({
            val server = try { VodRemoteServer.start(activity.applicationContext,backend(gen)) } catch (_: Exception) { null }
            ui.post {
                if (!visible || gen != generation) {
                    if (server != null) Thread({server.close()},"VodRemote-close").start()
                } else if (server == null) nav.toast = "Télécommande indisponible : vérifie le Wi-Fi et la compatibilité."
                else { remote = server; prompt(server) }
            }
        },"VodRemote-start").start()
    }
    private fun prompt(server: VodRemoteServer) {
        try {
            val bits = QRCodeWriter().encode(server.pairingText(),BarcodeFormat.QR_CODE,420,420)
            val color = IntArray(bits.width*bits.height) { i -> if (bits[i%bits.width,i/bits.width]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
            val picture = ImageView(activity).apply { setImageBitmap(Bitmap.createBitmap(color,bits.width,bits.height,Bitmap.Config.ARGB_8888))
                contentDescription = "QR code privé d’association"; adjustViewBounds = true }
            val message = TextView(activity).apply { text = "Scanne le QR avec l’appareil photo Android, copie le texte et ouvre VODTV. Ne partage pas le code."; textSize = 17f }
            val column = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(24,8,24,8)
                addView(message); addView(picture,LinearLayout.LayoutParams(300,300))
            }
            val popup = AlertDialog.Builder(activity).setTitle("Associer VODTV")
                .setView(column).setNegativeButton("Annuler",null).setPositiveButton("Autoriser",null).create()
            dialog = popup
            popup.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            popup.setOnDismissListener {
                if (dialog === popup) { dialog = null; stop() }
            }
            popup.show()
            popup.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            val yes = popup.getButton(AlertDialog.BUTTON_POSITIVE)
            yes.isEnabled = false
            yes.setOnClickListener {
                if (server.approve()) {
                    dialog = null
                    popup.dismiss()
                    nav.reset(Screen.Main(Screen.TAB_HOME))
                    nav.toast = "Télécommande VODTV connectée. Réglages pour arrêter."
                }
            }
            val start = android.os.SystemClock.elapsedRealtime()
            val poll = object : Runnable {
                override fun run() {
                    if (dialog !== popup) return
                    val ready = server.ready()
                    yes.isEnabled = ready
                    if (ready) message.text = "Un téléphone demande l’accès. Autorise-le seulement si c’est le tien."
                    if (android.os.SystemClock.elapsedRealtime()-start > 120_000L) { popup.dismiss(); return }
                    ui.postDelayed(this,350)
                }
            }
            ui.post(poll)
            ui.postDelayed({ if (remote === server) stop() },45*60_000L)
        } catch (_: RuntimeException) { stop(); nav.toast = "Le QR de télécommande n’a pas pu être affiché." }
    }
    private companion object { val ADULT = Regex("(^|[^a-z0-9])(adult(e|s)?|xxx|porn[o]?|18\\+)([^a-z0-9]|$)") }
}
