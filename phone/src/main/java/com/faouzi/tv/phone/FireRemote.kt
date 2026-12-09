package com.faouzi.tv.phone

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dadb.AdbKeyPair
import dadb.Dadb
import java.io.File
import java.util.concurrent.Executors

/**
 * Télécommande de la Fire TV par le Wi-Fi : le téléphone se connecte au débogage ADB de la clé (port 5555,
 * « Débogage ADB » activé dans Settings › My Fire TV › Developer Options) et envoie les touches avec
 * `input keyevent`. Marche dans toutes les applis de la clé (Netflix, YouTube, FaouziTV…).
 * La première fois, la télé demande d'autoriser le téléphone : cocher « Toujours autoriser » puis OK.
 */
class FireRemote(private val context: Context) {

    enum class State { OFF, CONNECTING, WAITING_TV, ON, ERROR }

    private val prefs = context.getSharedPreferences("remote", Context.MODE_PRIVATE)

    var host: String
        get() = prefs.getString("host", DEFAULT_HOST) ?: DEFAULT_HOST
        set(v) { prefs.edit().putString("host", v.trim()).apply(); disconnect() }

    var state by mutableStateOf(State.OFF)
        private set
    var message by mutableStateOf("")
        private set

    /** Un seul fil : les touches partent dans l'ordre où on les appuie. */
    private val exec = Executors.newSingleThreadExecutor()
    @Volatile private var dadb: Dadb? = null
    @Volatile private var packages: Set<String>? = null

    private fun keyPair(): AdbKeyPair {
        val dir = File(context.filesDir, "adb").apply { mkdirs() }
        val priv = File(dir, "adbkey")
        val pub = File(dir, "adbkey.pub")
        if (!priv.exists() || !pub.exists()) AdbKeyPair.generate(priv, pub)
        return AdbKeyPair.read(priv, pub)
    }

    private fun setState(s: State, msg: String = "") {
        android.os.Handler(android.os.Looper.getMainLooper()).post { state = s; message = msg }
    }

    /** Connexion (sur le fil de la télécommande). */
    private fun ensure(): Dadb {
        dadb?.let { return it }
        setState(State.CONNECTING, "Connexion à la Fire TV…")
        val h = host
        val ip = h.substringBefore(':')
        val port = h.substringAfter(':', "5555").toIntOrNull() ?: 5555
        // Si la télé n'a jamais vu ce téléphone, elle affiche « Autoriser le débogage ? » : on attend la réponse
        val waitHint = android.os.Handler(android.os.Looper.getMainLooper())
        val hint = Runnable { if (state == State.CONNECTING) { state = State.WAITING_TV; message = "Regarde la télé : choisis « Toujours autoriser » puis OK" } }
        waitHint.postDelayed(hint, 2500)
        try {
            val d = Dadb.create(ip, port, keyPair(), 6000, 60_000)
            val out = d.shell("echo ok").output.trim()
            if (out != "ok") throw java.io.IOException("réponse inattendue")
            dadb = d
            packages = null
            setState(State.ON, "Connecté à la Fire TV")
            return d
        } finally {
            waitHint.removeCallbacks(hint)
        }
    }

    private fun run(cmd: String, retry: Boolean = true) {
        exec.execute {
            try {
                ensure().shell(cmd)
            } catch (e: Exception) {
                // Connexion perdue (clé en veille, Wi-Fi coupé) : on réessaie une fois avec une nouvelle connexion
                closeQuietly()
                if (retry) {
                    try { ensure().shell(cmd); return@execute } catch (_: Exception) { closeQuietly() }
                }
                setState(State.ERROR, errorText(e))
            }
        }
    }

    private fun errorText(e: Exception): String {
        val m = (e.message ?: e.javaClass.simpleName)
        return when {
            m.contains("ECONNREFUSED", true) || m.contains("refused", true) ->
                "La Fire TV refuse la connexion : active « Débogage ADB » (Settings › My Fire TV › Developer Options)"
            m.contains("timed out", true) || m.contains("EHOSTUNREACH", true) || m.contains("ENETUNREACH", true) ->
                "Fire TV introuvable à l'adresse $host : vérifie qu'elle est allumée et sur le même Wi-Fi"
            else -> "Connexion impossible ($m)"
        }
    }

    fun connect() = exec.execute {
        try { ensure() } catch (e: Exception) { closeQuietly(); setState(State.ERROR, errorText(e)) }
    }

    private fun closeQuietly() {
        try { dadb?.close() } catch (_: Exception) { }
        dadb = null
    }

    fun disconnect() = exec.execute { closeQuietly(); setState(State.OFF) }

    fun key(code: Int) = run("input keyevent $code")

    fun longPress(code: Int) = run("input keyevent --longpress $code")

    /** Texte tapé sur le clavier du téléphone, envoyé dans le champ actif de la télé (lettres sans accents). */
    fun text(s: String) {
        if (s.isEmpty()) return
        val clean = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            .filter { it.code in 32..126 }
        if (clean.isEmpty()) return
        val escaped = clean.replace("%", "\\%").replace(" ", "%s").replace("'", "'\\''")
        run("input text '$escaped'")
    }

    /** Ouvre une appli de la télé (la première des paquets donnés qui est installée). */
    fun launch(vararg candidates: String) = exec.execute {
        try {
            val d = ensure()
            val installed = packages ?: d.shell("pm list packages").output.lines()
                .mapNotNull { it.trim().removePrefix("package:").takeIf { p -> p.isNotEmpty() } }.toSet().also { packages = it }
            val pkg = candidates.firstOrNull { it in installed }
            if (pkg == null) { setState(State.ON, "Appli pas installée sur la Fire TV"); return@execute }
            // Activité de lancement TV (Leanback) d'abord, sinon celle du téléphone
            val script = "c=\$(cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER $pkg | tail -n 1); " +
                "case \"\$c\" in */*) am start -n \"\$c\" ;; *) monkey -p $pkg -c android.intent.category.LAUNCHER 1 ;; esac"
            d.shell(script)
        } catch (e: Exception) {
            closeQuietly(); setState(State.ERROR, errorText(e))
        }
    }

    /** Ouvre la fiche d'un film / d'une série dans FaouziTV sur la télé (clé « movie:123 » ou « series:45 »). */
    fun openOnTv(itemKey: String) =
        run("am start -a android.intent.action.VIEW -d 'faouzitv://continue/$itemKey' com.faouzi.tv")

    fun openSettings() = run("am start -a android.settings.SETTINGS")

    companion object {
        const val DEFAULT_HOST = "192.168.1.10"

        // Codes des touches Android
        const val UP = 19; const val DOWN = 20; const val LEFT = 21; const val RIGHT = 22; const val OK = 23
        const val BACK = 4; const val HOME = 3; const val MENU = 82
        const val PLAY_PAUSE = 85; const val REWIND = 89; const val FORWARD = 90
        const val VOL_UP = 24; const val VOL_DOWN = 25; const val MUTE = 164
        const val SLEEP = 223; const val WAKEUP = 224; const val DEL = 67; const val ENTER = 66; const val SEARCH = 84

        val FAOUZITV = arrayOf("com.faouzi.tv")
        val NETFLIX = arrayOf("com.netflix.ninja", "com.netflix.mediaclient")
        val YOUTUBE = arrayOf("com.teamsmart.videomanager.tv", "com.liskovsoft.smarttubetv.beta", "com.liskovsoft.smarttubetv", "com.amazon.firetv.youtube", "com.google.android.youtube.tv")
        val DISNEY = arrayOf("com.disney.disneyplus")
        val DEEZER = arrayOf("deezer.android.tv", "deezer.android.app")
        val PRIME = arrayOf("com.amazon.avod", "com.amazon.firebat")
    }
}
