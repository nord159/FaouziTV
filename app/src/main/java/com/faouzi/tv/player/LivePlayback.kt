package com.faouzi.tv.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.faouzi.tv.data.Catalog
import com.faouzi.tv.data.LiveChannel
import com.faouzi.tv.data.UserStore

/** Lecteur TV en direct partagé (aperçu + plein écran), avec reconnexion automatique. */
class LivePlayback(private val context: Context, private val store: UserStore, private val catalog: Catalog) {

    private companion object {
        const val FREEZE_MS = 3500L
        /** Flux qui ne livre plus rien (chargement sans fin) : le lecteur attendrait parfois très longtemps. */
        const val STALL_MS = 10_000L
    }

    private var _player: ExoPlayer? = null
    val player: ExoPlayer
        get() = _player ?: Players.create(context, live = true).also { p ->
            _player = p
            p.addListener(listener)
            // Chaque image vidéo affichée : sert à repérer une image figée alors que le son continue
            p.setVideoFrameMetadataListener { _, _, _, _ -> lastFrameAt = android.os.SystemClock.elapsedRealtime() }
            p.addAnalyticsListener(stats)
            wdHandler.postDelayed(watchdog, 1000)
        }

    // ---------- Infos techniques (bandeau OK) ----------
    @Volatile private var videoDecoder = ""
    @Volatile private var dropped = 0
    @Volatile private var freezes = 0
    private val stats = object : androidx.media3.exoplayer.analytics.AnalyticsListener {
        override fun onVideoDecoderInitialized(e: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
            videoDecoder = decoderName
        }
        override fun onDroppedVideoFrames(e: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
            dropped += droppedFrames
        }
    }

    /** « H264 1920×1080 50 i/s · décodeur … · AC3 · perdues 12 · figée 1 · TS » */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun techInfo(): String {
        val p = _player ?: return ""
        val v = p.videoFormat
        val a = p.audioFormat
        fun codec(m: String?) = m?.substringAfter('/')?.uppercase()?.removePrefix("X-") ?: "?"
        val fmt = formats().getOrNull(formatIndex) ?: "?"
        return listOfNotNull(
            v?.let { "${codec(it.sampleMimeType)} ${it.width}×${it.height}" + (if (it.frameRate > 0) " ${it.frameRate.toInt()} i/s" else "") },
            videoDecoder.takeIf { it.isNotEmpty() }?.let { "déc. ${it.removePrefix("OMX.").removePrefix("c2.")}" },
            a?.let { codec(it.sampleMimeType) },
            "perdues $dropped",
            "figée $freezes",
            if (fmt == "m3u8") "HLS" else "TS",
        ).joinToString(" · ")
    }

    // ---------- Image figée (le son continue) : on relance le flux tout seul ----------
    @Volatile private var lastFrameAt = 0L
    private var freezeRestarts = 0
    private var lastFreezeAt = 0L
    private val watchdog = object : Runnable {
        override fun run() {
            val p = _player ?: return
            val now = android.os.SystemClock.elapsedRealtime()
            if (paused) delayMs = delayBase + (now - pausedAt)
            val hasVideo = p.videoSize.width > 0
            // Image figée alors que le son continue, ou flux bloqué en chargement (image ET son arrêtés)
            val frozen = p.isPlaying && now - lastFrameAt > FREEZE_MS
            val stalled = p.playWhenReady && p.playbackState == Player.STATE_BUFFERING && now - lastFrameAt > STALL_MS
            if (hasVideo && lastFrameAt > 0 && (frozen || stalled)) {
                val ch = streaming ?: current
                // Copie de NORDINE : image figée / bloquée = on passe tout de suite sur une autre version de la chaîne
                // (TF1 → TF1 HD → TF1 FHD…) si elle en a une, au lieu de relancer la même
                if (ch != null && timeshift == null && failover(if (frozen) "Image figée" else "Flux bloqué")) {
                    lastFrameAt = now; freezes++
                } else if (ch != null) {
                    // Pas plus de 3 relances en 2 minutes (sinon le flux lui-même est en cause)
                    if (now - lastFreezeAt > 120_000) freezeRestarts = 0
                    if (freezeRestarts < 3) {
                        freezeRestarts++; lastFreezeAt = now; freezes++
                        lastFrameAt = now
                        start(ch, keepFormatIndex = true)
                        val msg = if (frozen) "Image figée, relance…" else "Flux bloqué, relance…"
                        status = msg
                        wdHandler.postDelayed({ if (status == msg) status = "" }, 3000)
                    }
                }
            }
            rememberIfStable(p, now)
            wdHandler.postDelayed(this, 1000)
        }
    }

    // ---------- Copie de NORDINE : bascule automatique entre les versions d'une chaîne ----------
    /** Moments où l'image s'est remise à charger (saccades) pendant la lecture. */
    private val rebuffers = ArrayDeque<Long>()
    private var wasReady = false
    private var readyAt = 0L
    private var remembered = false

    /**
     * Passe sur une autre version de la même chaîne (pas encore essayée). Retourne false s'il n'y en a pas.
     * Le message dit ce qui se passe (« TF1 saccade : passage sur TF1 HD »).
     */
    private val failovers = ArrayDeque<Long>()

    private fun failover(reason: String): Boolean {
        val cur = current ?: return false
        // Pas plus de 6 bascules en 2 minutes (sinon c'est la connexion internet, pas la chaîne)
        val now = android.os.SystemClock.elapsedRealtime()
        while (failovers.isNotEmpty() && now - failovers.first() > 120_000) failovers.removeFirst()
        if (failovers.size >= 6) return false
        failovers.addLast(now)
        val variants = catalog.variantsOf(cur)
        if (variants.size < 2) return false
        val from = streaming ?: cur
        tried += from.id
        val next = variants.firstOrNull { it.id !in tried }
            ?: run {
                // Toutes essayées : on recommence le tour (le problème était peut-être passager)
                tried.clear(); tried += from.id
                variants.firstOrNull { it.id != from.id }
            } ?: return false
        tried += next.id
        retries = 0; formatIndex = 0
        rebuffers.clear()
        val msg = "$reason : passage sur ${next.name}"
        status = msg
        handler.postDelayed({ if (status == msg) status = "" }, 4000)
        start(next, keepFormatIndex = false)
        return true
    }

    /** Une version qui tourne bien depuis 90 s devient celle lancée la prochaine fois pour cette chaîne. */
    private fun rememberIfStable(p: ExoPlayer, now: Long) {
        if (remembered || !p.isPlaying || readyAt == 0L || now - readyAt < 90_000 || timeshift != null) return
        val cur = current ?: return
        val s = streaming ?: return
        remembered = true
        if (s.id == cur.id) return
        catalog.variantKey(cur)?.let { key -> if (store.liveVariant(key) != s.id) store.setLiveVariant(key, s.id) }
    }

    var current by mutableStateOf<LiveChannel?>(null)
        private set
    var status by mutableStateOf("")
        private set
    /** Version réellement lue (peut différer de [current] après une bascule sur un flux de secours). */
    var streaming by mutableStateOf<LiveChannel?>(null)
        private set
    private val tried = HashSet<Int>()

    // ---------- Pause du direct (différé) ----------
    private var timeshift: TimeshiftRecorder? = null
    /** Vrai pendant la pause (touche ⏯). */
    var paused by mutableStateOf(false)
        private set
    /** Retard sur le direct en ms (0 = en direct). */
    var delayMs by mutableStateOf(0L)
        private set
    private var pausedAt = 0L
    private var delayBase = 0L
    val inTimeshift: Boolean get() = timeshift != null

    /** ⏯ : met le direct en pause (enregistrement), ou reprend là où on s'était arrêté. */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun togglePause() {
        val p = _player ?: return
        val now = android.os.SystemClock.elapsedRealtime()
        if (paused) {
            // Reprise : la surveillance d'image figée repart de maintenant
            delayBase += now - pausedAt
            delayMs = delayBase
            paused = false
            lastFrameAt = now
            p.playWhenReady = true
            return
        }
        val ch = streaming ?: current ?: return
        val api = catalog.api ?: return
        paused = true
        pausedAt = now
        p.playWhenReady = false
        if (timeshift == null) {
            // On coupe le flux direct et on enregistre la suite dans un fichier (format TS)
            handler.removeCallbacksAndMessages(null)
            val rec = TimeshiftRecorder(context, api.liveUrl(ch.id, "ts"))
            timeshift = rec
            delayBase = 0L
            val source = androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory(GrowingFileDataSource.Factory(rec), Players.extractors())
                .createMediaSource(MediaItem.fromUri(android.net.Uri.fromFile(rec.file)))
            rec.start()
            p.setMediaSource(source)
            p.prepare()
        }
    }

    /** Revenir au direct (⏩, changement de chaîne…). */
    fun goLive() {
        val ch = streaming ?: current
        stopTimeshift()
        if (ch != null) start(ch, keepFormatIndex = true)
    }

    private fun stopTimeshift() {
        timeshift?.stop()
        timeshift = null
        paused = false
        delayMs = 0L; delayBase = 0L
    }

    /** Chaîne regardée juste avant (touche ← en plein écran). */
    var previous: LiveChannel? = null
        private set
    private var lastPlayed: LiveChannel? = null

    private val handler = Handler(Looper.getMainLooper())
    /** À part : les autres minuteries sont souvent toutes annulées d'un coup. */
    private val wdHandler = Handler(Looper.getMainLooper())
    private var retries = 0
    private var formatIndex = 0
    private var workingFormat: String? = null
    private var lastError: String? = null

    private fun formats(): List<String> = when (store.streamFormat) {
        "ts" -> listOf("ts")
        "hls" -> listOf("m3u8")
        // HLS d'abord : en TS, certains flux font figer l'image (le son continue) ; en HLS c'est stable
        else -> listOfNotNull(workingFormat).plus(listOf("m3u8", "ts")).distinct()
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (state == Player.STATE_BUFFERING && wasReady && player.playWhenReady && timeshift == null) {
                // Saccades : 3 rechargements en 1 minute = cette version passe mal, on en essaie une autre
                rebuffers.addLast(now)
                while (rebuffers.isNotEmpty() && now - rebuffers.first() > 60_000) rebuffers.removeFirst()
                if (rebuffers.size >= 3) { wasReady = false; if (failover("Ça saccade")) return }
            }
            wasReady = state == Player.STATE_READY
            if (state == Player.STATE_READY && readyAt == 0L) readyAt = now
            if (state == Player.STATE_READY) {
                retries = 0; status = ""
                if (store.streamFormat == "auto") workingFormat = formats().getOrNull(formatIndex)
            }
            if (state == Player.STATE_ENDED) {
                // Fin de l'enregistrement de la pause (place pleine, flux coupé) : retour au direct
                if (timeshift != null) { goLive(); return }
                scheduleRetry()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (timeshift != null) {
                // Problème pendant le différé : on revient simplement au direct
                status = "Retour au direct"
                handler.postDelayed({ if (status == "Retour au direct") status = "" }, 3000)
                goLive(); return
            }
            val (kind, http) = classifyError(error)
            lastError = com.faouzi.tv.util.ProviderErrors.message(kind, http)
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                player.seekToDefaultPosition(); player.prepare(); return
            }
            // En auto : on essaie d'abord l'autre format
            val fmts = formats()
            val ch = streaming ?: current ?: return
            if (retries == 0 && formatIndex + 1 < fmts.size) {
                formatIndex++
                start(ch, keepFormatIndex = true)
                return
            }
            // Puis une autre version de la même chaîne (TF1 HD → TF1 FHD → TF1…)
            val next = catalog.variantsOf(current ?: ch).firstOrNull { it.id !in tried }
            if (next != null) {
                tried += next.id
                retries = 0; formatIndex = 0
                status = "Flux coupé, passage sur une autre version…"
                start(next, keepFormatIndex = false)
                return
            }
            scheduleRetry()
        }
    }

    private fun scheduleRetry() {
        val ch = streaming ?: current ?: return
        if (retries >= 6) {
            // On ne laisse plus tomber : nouvel essai toutes les 30 s (et tout de suite quand internet revient)
            status = (lastError ?: "Flux indisponible.") + " Nouvel essai automatique dans 30 s, ou change de chaîne."
            handler.removeCallbacksAndMessages(null)
            handler.postDelayed({ if (streaming?.id == ch.id && current != null) { formatIndex = 0; start(ch, keepFormatIndex = true) } }, 30_000)
            return
        }
        retries++
        status = "Reconnexion… ($retries/6)"
        val delay = 1000L * (1 shl (retries - 1)).coerceAtMost(16)
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ if (streaming?.id == ch.id) { formatIndex = 0; start(ch, keepFormatIndex = true) } }, delay)
    }

    /** Internet revient (box redémarrée, Wi-Fi retrouvé) : on relance tout de suite la chaîne si elle était coupée. */
    private val netCallback = object : android.net.ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: android.net.Network) {
            handler.post {
                val ch = current ?: return@post
                val p = _player ?: return@post
                if (timeshift != null) return@post
                val broken = p.playerError != null || p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED || retries > 0
                if (!broken) return@post
                retries = 0; formatIndex = 0; lastError = null
                status = "Internet revenu : reprise du direct…"
                handler.removeCallbacksAndMessages(null)
                start(streaming ?: ch, keepFormatIndex = false)
            }
        }
    }

    init {
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            cm.registerNetworkCallback(android.net.NetworkRequest.Builder()
                .addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), netCallback)
        } catch (_: Exception) { }
    }

    fun play(ch: LiveChannel) {
        val wasShifted = timeshift != null
        if (wasShifted) stopTimeshift()
        if (!wasShifted && current?.id == ch.id && player.playbackState != Player.STATE_IDLE && player.playerError == null) {
            player.playWhenReady = true; return
        }
        lastPlayed?.let { if (it.id != ch.id) previous = it }
        lastPlayed = ch
        retries = 0; formatIndex = 0; lastError = null
        tried.clear(); tried += ch.id
        dropped = 0; freezes = 0
        handler.removeCallbacksAndMessages(null)
        current = ch
        start(ch, keepFormatIndex = false)
        store.lastLiveChannel = ch.id
        store.lastLiveSnapshot = ch
        store.addRecentChannel(ch.id)
    }

    private fun start(ch: LiveChannel, keepFormatIndex: Boolean) {
        if (timeshift != null) stopTimeshift()
        if (!keepFormatIndex) formatIndex = 0
        if (streaming?.id != ch.id) { readyAt = 0L; remembered = false; rebuffers.clear() }
        wasReady = false
        streaming = ch
        val api = catalog.api ?: return
        val ext = formats().getOrElse(formatIndex) { "ts" }
        val item = MediaItem.Builder()
            .setUri(api.liveUrl(ch.id, ext))
            .setMimeType(if (ext == "m3u8") MimeTypes.APPLICATION_M3U8 else MimeTypes.VIDEO_MP2T)
            // Vitesse fixe (1x) : sans ça le lecteur accélère / ralentit sans cesse pour coller au direct,
            // ce qui fait perdre des images sur la Fire TV. Décalage par défaut du flux HLS (plus de marge).
            .setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setMinPlaybackSpeed(1f).setMaxPlaybackSpeed(1f).build())
            .build()
        status = if (retries == 0 && streaming?.id == current?.id) "" else status
        lastFrameAt = 0L // pas de surveillance tant que la première image n'est pas arrivée
        player.setMediaItem(item)
        player.prepare()
        player.playWhenReady = true
    }

    fun stop() {
        stopTimeshift()
        handler.removeCallbacksAndMessages(null)
        _player?.stop()
        current = null; streaming = null
        status = ""
    }

    fun release() {
        stopTimeshift()
        handler.removeCallbacksAndMessages(null)
        wdHandler.removeCallbacksAndMessages(null)
        _player?.release()
        _player = null
        current = null; streaming = null
    }
}
