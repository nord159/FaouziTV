package com.faouzi.tv.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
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

    private var _player: ExoPlayer? = null
    val player: ExoPlayer
        get() = _player ?: Players.create(context, live = true).also { p ->
            _player = p
            p.addListener(listener)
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
        val fmt = streamingFormat
        return listOfNotNull(
            v?.let { "${codec(it.sampleMimeType)} ${it.width}×${it.height}" + (if (it.frameRate > 0) " ${it.frameRate.toInt()} i/s" else "") },
            videoDecoder.takeIf { it.isNotEmpty() }?.let { "déc. ${it.removePrefix("OMX.").removePrefix("c2.")}" },
            a?.let { codec(it.sampleMimeType) },
            "perdues $dropped",
            "figée $freezes",
            fmt?.let { transportLabel(it) },
            stableLiveStatus,
        ).joinToString(" · ")
    }

    // ---------- Surveillance Direct : progression du décodeur, jamais l’absence de rappel de métadonnées ----------
    /** Décalage réellement mesuré ou raison de son indisponibilité, distinct du bandeau d’erreur. */
    var stableLiveStatus by mutableStateOf<String?>(null)
        private set
    private var stableLiveRequested = false
    private var stableHls = false
    private var initialStableSeekChecked = false
    private val localStableRetries = HashSet<Int>()

    private fun updateStableLive(p: ExoPlayer): Boolean {
        if (!stableLiveRequested || current == null || paused || inTimeshift) {
            stableLiveStatus = null
            return false
        }
        if (!stableHls) {
            stableLiveStatus = "Direct stabilisé indisponible : ce flux est en TS."
            return false
        }
        if (p.playbackState != Player.STATE_READY) {
            stableLiveStatus = "Direct stabilisé : ouverture du flux HLS…"
            return false
        }
        if (!p.isCurrentMediaItemLive) {
            stableLiveStatus = "Direct stabilisé indisponible : le flux ne signale pas de direct."
            return false
        }
        val offset = p.currentLiveOffset
        if (offset < 0) {
            stableLiveStatus = "Direct stabilisé : décalage non mesurable sur ce flux."
            return false
        }
        val position = p.currentPosition
        val seconds = offset / 1_000
        stableLiveStatus = if (StableLivePolicy.shortWindow(position, offset)) {
            "Direct stabilisé : ${seconds}s mesurées, historique trop court pour 90s."
        } else {
            "Direct stabilisé : ${seconds}s mesurées (cible 90s)."
        }
        // L'option fixe déjà la cible Media3 au chargement ; une balise HLS de début peut
        // toutefois l'ignorer. Ne corriger qu'une fois, loin du zapping normal.
        if (initialStableSeekChecked || !p.isPlaying || p.duration < 0) return false
        initialStableSeekChecked = true
        val to = StableLivePolicy.initialBackSeek(position, p.duration, offset, p.isCurrentMediaItemSeekable)
        if (to == StableLivePolicy.NO_SEEK) return false
        android.util.Log.i("FaouziLive", "STABLE_OFFSET : position ajustée dans la fenêtre HLS")
        recovery.resetObservation()
        p.seekTo(to)
        return true
    }

    private fun recoverInsideStableBuffer(p: ExoPlayer, ch: LiveChannel, now: Long): Boolean {
        if (!stableHls || !p.isCurrentMediaItemLive || ch.id in localStableRetries) return false
        val to = StableLivePolicy.inBufferSeek(p.currentPosition, p.duration, p.bufferedPosition,
            p.currentLiveOffset, p.isCurrentMediaItemSeekable)
        if (to == StableLivePolicy.NO_SEEK || !recovery.takeAttempt(now)) return false
        localStableRetries += ch.id
        recovery.resetObservation()
        android.util.Log.i("FaouziLive", "STABLE_LOCAL_RECOVERY : reprise dans le tampon HLS")
        val msg = "Reprise de l’image dans la réserve du direct…"
        status = msg
        wdHandler.postDelayed({ if (status == msg) status = "" }, 3000)
        p.seekTo(to)
        return true
    }

    private val recovery = LiveRecoveryMonitor()
    private val firstPicture = LiveFirstPicture()
    private var videoSampleReported = false
    private val firstPictureStatus = "Le son tourne, mais aucune nouvelle image vidéo n’arrive."
    /** Plus aucune relance possible : l'écran plein écran peut alors ouvrir le lecteur de secours (VLC, MX Player). */
    val recoveryExhausted = "Lecture instable. Change de chaîne pour réessayer."
    private val watchdog = object : Runnable {
        @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
        override fun run() {
            val p = _player ?: return
            val now = android.os.SystemClock.elapsedRealtime()
            if (nativeHlsShift) {
                val offset = p.currentLiveOffset
                if (offset >= 0L) delayMs = offset
            } else if (paused) delayMs = delayBase + (now - pausedAt)
            if (updateStableLive(p)) {
                wdHandler.postDelayed(this, 1000)
                return
            }
            val live = current != null && !providerDenied && !paused && !inTimeshift && p.playWhenReady && p.playerError == null
            val buffering = live && p.playbackState == Player.STATE_BUFFERING
            val playingVideo = live && p.isPlaying && p.videoSize.width > 0
            val counters = if (playingVideo) p.videoDecoderCounters else null
            val rendered = counters?.renderedOutputBufferCount ?: 0
            val readyAndPlaying = live && p.playbackState == Player.STATE_READY && p.isPlaying
            val audioSelected = readyAndPlaying && p.currentTracks.isTypeSelected(C.TRACK_TYPE_AUDIO)
            val videoSelected = readyAndPlaying && p.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO)
            val noPicture = firstPicture.sample(now, readyAndPlaying, audioSelected, rendered)
            // Son sans aucune image en TS : peut-être un flux sans séparateur d'images (AUD).
            // On relance une fois en découpant nous-mêmes les images.
            if (noPicture && videoSelected && streamingFormat == "ts" && !detectAccessUnits) {
                val ch = streaming ?: current
                if (ch != null) {
                    detectAccessUnits = true
                    android.util.Log.i("FaouziLive", "AUDIO_WITHOUT_IMAGE : relance TS avec découpage des images")
                    handler.removeCallbacksAndMessages(null)
                    start(ch, keepFormatIndex = true)
                    wdHandler.postDelayed(this, 1000)
                    return
                }
            }
            if (noPicture) {
                if (status.isEmpty()) status = firstPictureStatus
                if (!videoSampleReported) {
                    // Pure technique : pas de média, canal, URL, nom de profil ou identifiants.
                    android.util.Log.i("FaouziLive", "AUDIO_WITHOUT_IMAGE videoTrack=" +
                        videoSelected + " width=" + p.videoSize.width + " rendered=" + rendered)
                    videoSampleReported = true
                }
            } else if (status == firstPictureStatus) status = ""
            counters?.ensureUpdated()
            if (current != null) {
                val wall = System.currentTimeMillis()
                val guide = if (playingVideo && (counters?.renderedOutputBufferCount ?: 0) > 0) {
                    streaming?.let { catalog.cachedEpg(it.id) }?.filter {
                        it.start < wall + 120_000L && it.end > wall - 120_000L
                    }?.singleOrNull()
                } else null
                val nonFootball = guide != null && guide.start <= wall - 120_000L &&
                    guide.end >= wall + 120_000L &&
                    com.faouzi.tv.data.Fennecs.knownNonFootball(guide.title, guide.description)
                com.faouzi.tv.data.Fennecs.setDirectWatching(!nonFootball)
            }
            val problem = recovery.sample(now, live, buffering, playingVideo, counters,
                counters?.renderedOutputBufferCount ?: 0)
            if (problem != LiveRecoveryMonitor.Problem.NONE) {
                val ch = streaming ?: current
                val reason = when (problem) {
                    LiveRecoveryMonitor.Problem.FROZEN_VIDEO -> "Image figée"
                    LiveRecoveryMonitor.Problem.STALLED_START -> "Image bloquée au démarrage"
                    else -> "Flux bloqué"
                }
                if (ch != null && problem == LiveRecoveryMonitor.Problem.FROZEN_VIDEO &&
                    recoverInsideStableBuffer(p, ch, now)) {
                    freezes++
                } else if (ch != null && failover(reason, now)) {
                    freezes++
                } else if (ch != null && recovery.takeAttempt(now)) {
                    freezes++
                    android.util.Log.i("FaouziLive", "${problem.name} : relance transport=${transportLabel(streamingFormat)}")
                    val alternate = formatIndex + 1 < formats().size
                    if (alternate) formatIndex++
                    handler.removeCallbacksAndMessages(null)
                    start(ch, keepFormatIndex = true)
                    val msg = if (alternate) "$reason, autre format…" else "$reason, relance…"
                    status = msg
                    wdHandler.postDelayed({ if (status == msg) status = "" }, 3000)
                } else if (ch != null && status != recoveryExhausted) {
                    status = recoveryExhausted
                    android.util.Log.i("FaouziLive", "Plafond de relances du Direct atteint")
                }
            } else if (status == recoveryExhausted && recovery.hasRecentVideo(now)) {
                status = ""
            }
            rememberIfStable(now)
            wdHandler.postDelayed(this, 1000)
        }
    }

    // ---------- Copie de NORDINE : bascule automatique entre les versions d'une chaîne ----------
    /** Moments où l'image s'est remise à charger (saccades) pendant la lecture. */
    private val rebuffers = ArrayDeque<Long>()
    private var wasReady = false
    private var remembered = false

    /**
     * Passe sur une autre version de la même chaîne (pas encore essayée). Retourne false s'il n'y en a pas.
     * Le message dit ce qui se passe (« TF1 saccade : passage sur TF1 HD »).
     */
    private fun failover(reason: String, now: Long): Boolean {
        if (providerDenied) return false
        val cur = current ?: return false
        val from = streaming ?: cur
        val next = catalog.variantsOf(cur)
            .firstOrNull { it.id != from.id && it.id !in tried } ?: return false
        if (!recovery.takeAttempt(now)) return false
        tried += from.id
        tried += next.id
        retries = 0; formatIndex = 0
        rebuffers.clear()
        val msg = "$reason : passage sur ${next.name}"
        android.util.Log.i("FaouziLive", when (reason) {
            "Image figée" -> "FROZEN_VIDEO : bascule vers une variante"
            "Flux bloqué" -> "STALLED_BUFFER : bascule vers une variante"
            else -> "REBUFFER : bascule vers une variante"
        })
        start(next, keepFormatIndex = false)
        status = msg
        handler.postDelayed({ if (status == msg) status = "" }, 4000)
        return true
    }

    /** Une version qui tourne bien depuis 90 s devient celle lancée la prochaine fois pour cette chaîne. */
    private fun rememberIfStable(now: Long) {
        if (remembered || !recovery.hasStableVideo(now)) return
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
    private var nativeHlsShift by mutableStateOf(false)
    /** Vrai pendant la pause (touche ⏯). */
    var paused by mutableStateOf(false)
        private set
    /** Retard sur le direct en ms (0 = en direct). */
    var delayMs by mutableStateOf(0L)
        private set
    private var pausedAt = 0L
    private var delayBase = 0L
    val inTimeshift: Boolean get() = timeshift != null || nativeHlsShift

    /** ⏯ : met le direct en pause (enregistrement), ou reprend là où on s'était arrêté. */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun togglePause() {
        val p = _player ?: return
        val now = android.os.SystemClock.elapsedRealtime()
        if (paused) {
            if (nativeHlsShift && (p.playerError != null || p.playbackState == Player.STATE_ENDED)) {
                goLive()
                status = "La position a expiré, reprise de la chaîne."
                return
            }
            // La lecture en différé ne déclenche pas la surveillance du Direct.
            delayBase += now - pausedAt
            if (!nativeHlsShift) delayMs = delayBase
            paused = false
            recovery.resetObservation()
            p.playWhenReady = true
            return
        }
        val ch = streaming ?: current ?: return
        if (streamingFormat == "m3u8" && (p.isCurrentMediaItemSeekable || nativeHlsShift)) {
            handler.removeCallbacksAndMessages(null)
            nativeHlsShift = true
            paused = true
            com.faouzi.tv.data.Fennecs.setDirectWatching(true)
            pausedAt = now
            delayMs = p.currentLiveOffset.coerceAtLeast(0L)
            p.pause()
            recovery.resetObservation()
            return
        }
        if (streamingFormat == "m3u8" && (store.stableLive || store.streamFormat == "hls")) {
            status = "Cette version de la chaîne ne permet pas la pause."
            val msg = status
            handler.postDelayed({ if (status == msg) status = "" }, 3500)
            return
        }
        val api = catalog.api ?: return
        paused = true
        com.faouzi.tv.data.Fennecs.setDirectWatching(true)
        pausedAt = now
        p.playWhenReady = false
        if (timeshift == null) {
            // On coupe le flux direct et on enregistre la suite dans un fichier (format TS)
            handler.removeCallbacksAndMessages(null)
            val rec = TimeshiftRecorder(context, api.liveUrl(ch.id, "ts"))
            timeshift = rec
            delayBase = 0L
            val source = androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory(GrowingFileDataSource.Factory(rec), Players.liveExtractors(detectAccessUnits))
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
        nativeHlsShift = false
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
    private var activeFormatPreference = "auto"
    private var streamingFormat: String? = null
    private var lastError: String? = null
    private var providerDenied = false
    /** Secours seulement : découper les images du TS nous-mêmes (flux sans séparateur AUD). */
    private var detectAccessUnits = false

    private var activeFormats = StableLivePolicy.formats("auto", false)
    private fun formats(): List<String> = activeFormats
    private fun transportLabel(ext: String?): String =
        when (ext) { "m3u8" -> "HLS"; "ts" -> "TS"; else -> "inconnu" }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (state == Player.STATE_BUFFERING && wasReady && player.playWhenReady && timeshift == null && !paused) {
                // Saccades : 3 rechargements en 1 minute = cette version passe mal, on en essaie une autre
                rebuffers.addLast(now)
                while (rebuffers.isNotEmpty() && now - rebuffers.first() > 60_000) rebuffers.removeFirst()
                if (rebuffers.size >= 3) { wasReady = false; if (failover("Ça saccade", now)) return }
            }
            wasReady = state == Player.STATE_READY
            if (state == Player.STATE_READY) {
                retries = 0; status = ""
            }
            if (state == Player.STATE_ENDED) {
                // Fin de l'enregistrement de la pause (place pleine, flux coupé) : retour au direct
                if (nativeHlsShift && paused) return
                if (timeshift != null) { goLive(); return }
                scheduleRetry()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (nativeHlsShift && paused) {
                status = "La pause a expiré. Appuie sur Lecture pour reprendre la chaîne."
                return
            }
            if (timeshift != null) {
                // Problème pendant le différé : on revient simplement au direct
                status = "Retour au direct"
                handler.postDelayed({ if (status == "Retour au direct") status = "" }, 3000)
                goLive(); return
            }
            val (kind, http) = classifyError(error)
            android.util.Log.i("FaouziLive",
                "PLAYER_ERROR transport=${transportLabel(streamingFormat)} type=${kind.name} code=${error.errorCode}")
            lastError = com.faouzi.tv.util.ProviderErrors.message(kind, http)
            if (LiveAccessPolicy.refused(http ?: 0)) {
                providerDenied = true
                handler.removeCallbacksAndMessages(null)
                recovery.resetObservation()
                status = LiveAccessPolicy.message(http ?: 0)
                return
            }
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                if (recovery.takeAttempt(android.os.SystemClock.elapsedRealtime())) {
                    recovery.resetObservation()
                    player.seekToDefaultPosition(); player.prepare()
                } else {
                    status = recoveryExhausted
                }
                return
            }
            // En auto : on essaie d'abord l'autre format
            val fmts = formats()
            val ch = streaming ?: current ?: return
            if (retries == 0 && formatIndex + 1 < fmts.size) {
                if (!recovery.takeAttempt(android.os.SystemClock.elapsedRealtime())) {
                    status = recoveryExhausted
                    return
                }
                formatIndex++
                start(ch, keepFormatIndex = true)
                return
            }
            // Puis une autre version de la même chaîne (TF1 HD → TF1 FHD → TF1…)
            val next = catalog.variantsOf(current ?: ch).firstOrNull { it.id !in tried }
            if (next != null) {
                if (!recovery.takeAttempt(android.os.SystemClock.elapsedRealtime())) {
                    status = recoveryExhausted
                    return
                }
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
        if (paused || providerDenied) return
        retries++
        val delay = 1000L * (1 shl (retries - 1).coerceIn(0, 4))
        status = "Reconnexion du Direct…"
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({
            if (!paused && !providerDenied && streaming?.id == ch.id && current != null) {
                if (recovery.takeAttempt(android.os.SystemClock.elapsedRealtime())) {
                    start(ch, keepFormatIndex = true)
                } else {
                    status = recoveryExhausted
                }
            }
        }, delay)
    }

    /** Internet revient (box redémarrée, Wi-Fi retrouvé) : on relance tout de suite la chaîne si elle était coupée. */
    private val netCallback = object : android.net.ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: android.net.Network) {
            handler.post {
                val ch = current ?: return@post
                val p = _player ?: return@post
                if (timeshift != null || paused || providerDenied) return@post
                val broken = p.playerError != null || p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED || retries > 0
                if (!broken || !recovery.takeAttempt(android.os.SystemClock.elapsedRealtime())) return@post
                retries = 0; lastError = null
                status = "Internet revenu : reprise du direct…"
                handler.removeCallbacksAndMessages(null)
                start(streaming ?: ch, keepFormatIndex = true)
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
        val wasShifted = inTimeshift
        if (wasShifted) stopTimeshift()
        val requested = store.stableLive
        val preference = store.streamFormat
        if (!wasShifted && requested == stableLiveRequested && preference == activeFormatPreference && current?.id == ch.id &&
            player.playbackState != Player.STATE_IDLE && player.playerError == null) {
            player.playWhenReady = true; return
        }
        lastPlayed?.let { if (it.id != ch.id) previous = it }
        lastPlayed = ch
        retries = 0; formatIndex = 0; lastError = null
        recovery.resetForChannel()
        providerDenied = false
        detectAccessUnits = false
        stableLiveRequested = requested
        activeFormatPreference = preference
        val configured = StableLivePolicy.formats(preference, requested)
        // Figer la liste pendant cet essai : la réponse du compte peut arriver pendant la lecture.
        activeFormats = catalog.api?.liveFormats(configured) ?: configured
        localStableRetries.clear()
        tried.clear(); tried += ch.id
        dropped = 0; freezes = 0
        handler.removeCallbacksAndMessages(null)
        current = ch
        start(ch, keepFormatIndex = false)
        store.lastLiveChannel = ch.id
        store.lastLiveSnapshot = ch
        store.addRecentChannel(ch.id)
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun start(ch: LiveChannel, keepFormatIndex: Boolean) {
        com.faouzi.tv.data.Fennecs.setDirectWatching(true)
        if (inTimeshift) stopTimeshift()
        if (!keepFormatIndex) formatIndex = 0
        if (streaming?.id != ch.id) {
            remembered = false
            rebuffers.clear()
            detectAccessUnits = false
        }
        wasReady = false
        streaming = ch
        val api = catalog.api ?: return
        val choices = formats()
        if (choices.isEmpty()) {
            providerDenied = true // N’émettre aucune requête si la source ne propose pas ce format.
            handler.removeCallbacksAndMessages(null)
            recovery.resetObservation()
            streamingFormat = null
            _player?.stop()
            status = "Ce format n’est pas proposé par la source. Choisis Auto dans les réglages."
            return
        }
        formatIndex = formatIndex.coerceIn(0, choices.lastIndex)
        val ext = choices[formatIndex]
        streamingFormat = ext
        stableHls = stableLiveRequested && ext == "m3u8"
        initialStableSeekChecked = false
        stableLiveStatus = if (!stableLiveRequested) null else if (stableHls) {
            "Direct stabilisé : ouverture du flux HLS…"
        } else {
            "Direct stabilisé indisponible : ce flux est en TS."
        }
        android.util.Log.i("FaouziLive",
            "STREAM_START transport=${transportLabel(ext)} stable=${if (stableHls) "oui" else "non"}")
        val liveConfiguration = MediaItem.LiveConfiguration.Builder()
            .setMinPlaybackSpeed(1f).setMaxPlaybackSpeed(1f)
        if (stableHls) liveConfiguration.setTargetOffsetMs(StableLivePolicy.TARGET_MS)
        val item = MediaItem.Builder()
            .setUri(api.liveUrl(ch.id, ext))
            .setMimeType(if (ext == "m3u8") MimeTypes.APPLICATION_M3U8 else MimeTypes.VIDEO_MP2T)
            // Vitesse fixe (1x) : sans ça le lecteur accélère / ralentit sans cesse pour coller au direct,
            // ce qui fait perdre des images sur la Fire TV. Décalage par défaut du flux HLS (plus de marge).
            .setLiveConfiguration(liveConfiguration.build())
            .build()
        status = if (retries == 0 && streaming?.id == current?.id) "" else status
        recovery.resetObservation()
        firstPicture.reset()
        videoSampleReported = false
        if (ext == "ts") {
            // TS : lecteur de flux réglé pour ne pas couper chaque image en deux (voir Players.liveExtractors)
            val source = androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory(
                Players.http(), Players.liveExtractors(detectAccessUnits)).createMediaSource(item)
            player.setMediaSource(source)
        } else {
            player.setMediaItem(item)
        }
        player.prepare()
        player.playWhenReady = true
    }

    fun stop() {
        stopTimeshift()
        handler.removeCallbacksAndMessages(null)
        recovery.resetObservation()
        _player?.stop()
        current = null; streaming = null
        com.faouzi.tv.data.Fennecs.setDirectWatching(false)
        streamingFormat = null
        status = ""
        stableLiveStatus = null
    }

    fun release() {
        stopTimeshift()
        handler.removeCallbacksAndMessages(null)
        wdHandler.removeCallbacksAndMessages(null)
        _player?.release()
        _player = null
        stableLiveStatus = null
        streamingFormat = null
        current = null; streaming = null
        com.faouzi.tv.data.Fennecs.setDirectWatching(false)
    }
}
