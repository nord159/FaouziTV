package com.faouzi.tv.ui

import android.view.KeyEvent as AKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.C as MC
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import com.faouzi.tv.FaouziApp
import com.faouzi.tv.data.ContentType
import com.faouzi.tv.data.Episode
import com.faouzi.tv.data.SeriesInfo
import com.faouzi.tv.player.NightMode
import com.faouzi.tv.player.Players
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private data class TrackChoice(val label: String, val selected: Boolean, val keep: Boolean = false, val apply: () -> Unit)

/** Lecteur films / épisodes, inspiré de Netflix. */
@Composable
fun PlayerScreen(s: Screen.Player, nav: Nav) {
    val app = FaouziApp.instance
    val context = LocalContext.current
    val req = s.request
    val player = remember { Players.create(context, live = false) }
    val isSeries = req.type == ContentType.SERIES
    // Version en panne la dernière fois : on ouvre directement celle qui avait marché
    val fallback = remember { if (req.type == ContentType.SERIES) null else app.store.fallbackFor(req.itemId)?.takeIf { app.catalog.movie(it) != null } }
    var movieId by remember { mutableIntStateOf(fallback ?: req.itemId) }
    val triedVersions = remember { mutableSetOf(fallback ?: req.itemId) }
    var autoSwitched by remember { mutableStateOf(fallback != null) }
    val movie = if (!isSeries) app.catalog.movie(movieId) else null
    // Les autres versions du film (calculées une fois, hors du fil principal)
    val versions by androidx.compose.runtime.produceState(emptyList<com.faouzi.tv.data.VodItem>(), req.itemId) {
        // Films seulement : pour une série, req.itemId est l'id de la série (un film peut avoir le même numéro)
        if (isSeries) return@produceState
        val m = app.catalog.movie(req.itemId) ?: return@produceState
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { app.catalog.versionsOf(m) }
    }
    val seriesItem = if (isSeries) app.catalog.seriesItem(req.itemId) else null
    val api = app.catalog.api

    var seriesInfo by remember { mutableStateOf<SeriesInfo?>(if (isSeries) app.catalog.cachedSeriesInfo(req.itemId) else null) }
    var episode by remember {
        mutableStateOf(
            if (isSeries) Episode(req.episodeId, req.season, req.episodeNum, req.episodeTitle, req.ext, "", null, 0) else null
        )
    }
    val nextEp = seriesInfo?.let { info -> episode?.let { info.next(it) } }
    // Saga (Dragon Ball → Z → Super…) : à la fin de la dernière partie regardée, la partie suivante
    var sagaNext by remember { mutableStateOf<Pair<PlayRequest, String>?>(null) }

    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(true) }
    var buffering by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var controls by remember { mutableStateOf(false) }
    var lastInteraction by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var seekTarget by remember { mutableStateOf<Long?>(null) }
    var trackMenu by remember { mutableStateOf<Int?>(null) } // TRACK_TYPE_AUDIO ou TEXT, ou VERSION_MENU
    var nextCancelled by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(-1) }
    var retries by remember { mutableIntStateOf(0) }
    var watchedMs by remember { mutableLongStateOf(0L) }
    var credited by remember { mutableStateOf(false) }
    var ended by remember { mutableStateOf(false) }
    var speed by remember { mutableStateOf(1f) }
    var skipIntroDone by remember { mutableStateOf(false) }
    var autoNextCount by remember { mutableIntStateOf(0) }
    var stillWatching by remember { mutableStateOf(false) }
    var langApplied by remember { mutableStateOf(false) }
    var fatal by remember { mutableStateOf(false) } // erreur définitive : bouton « Réessayer »
    // Sous-titres français téléchargés (OpenSubtitles) pour le film / l'épisode [extSubFor], affichés par l'appli
    // (on peut les avancer / retarder sans relancer la vidéo)
    var extCues by remember { mutableStateOf<List<com.faouzi.tv.util.Srt.Cue>?>(null) }
    var extSubFor by remember { mutableStateOf("") }
    var extCands by remember { mutableStateOf<List<com.faouzi.tv.data.Subs.Cand>>(emptyList()) }
    var extIndex by remember { mutableIntStateOf(0) }
    var subOffset by remember { mutableLongStateOf(0L) }
    var subTriedFor by remember { mutableStateOf("") }
    var subSearching by remember { mutableStateOf(false) }
    // Générique de début (TheIntroDB) de l'épisode en cours
    var intro by remember { mutableStateOf<com.faouzi.tv.data.Intro.Seg?>(null) }
    var introFor by remember { mutableStateOf("") }
    val retryFr = remember { FocusRequester() }
    val coScope = androidx.compose.runtime.rememberCoroutineScope()
    var retryJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val skipFr = remember { FocusRequester() }
    val stillFr = remember { FocusRequester() }

    val rootFr = remember { FocusRequester() }
    val seekFr = remember { FocusRequester() }
    // ↓ depuis la vidéo : focus directement sur les boutons (Pause, Audio, Sous-titres…), pas besoin d'OK.
    // Demandé après l'affichage de la barre (avant, la demande partait trop tôt et se perdait).
    val buttonsFr = remember { FocusRequester() }
    var focusAsk by remember { mutableIntStateOf(0) } // 1 = barre de lecture, 2 = boutons
    var focusSeq by remember { mutableIntStateOf(0) }
    var buttonsFocused by remember { mutableStateOf(false) }
    var seekFocused by remember { mutableStateOf(false) }
    // Nombre de pistes audio de la vidéo en cours (pour savoir s'il y a un choix de langue)
    var audioTracks by remember { mutableIntStateOf(0) }
    val nextFr = remember { FocusRequester() }

    val title = movie?.title ?: seriesItem?.title ?: ""
    val subtitle = episode?.let { e -> "S${e.season}É${e.episodeNum}" + (e.title.takeIf { it.isNotBlank() && !it.contains(title, true) }?.let { " · $it" } ?: "") } ?: ""

    /** Ce qui est lu en ce moment (film, ou série + saison + épisode) : les sous-titres téléchargés lui sont liés. */
    fun mediaKey(): String = if (isSeries) episode?.let { "s${req.itemId}:${it.season}:${it.episodeNum}" }.orEmpty() else "m$movieId"

    /** Langue de la version lue (catégorie / nom du fournisseur) : VOSTFR = sous-titres déjà incrustés dans l'image. */
    fun currentLang(): String = if (isSeries) episode?.lang?.ifEmpty { null } ?: seriesItem?.lang.orEmpty() else app.catalog.movie(movieId)?.lang.orEmpty()

    fun urlFor(): String? = when {
        api == null -> null
        isSeries -> episode?.let { api.episodeUrl(it.id, it.ext) }
        else -> api.movieUrl(movieId, app.catalog.movie(movieId)?.ext ?: req.ext)
    }

    fun start(from: Long) {
        val url = urlFor() ?: return
        error = null; fatal = false; buffering = true; ended = false; langApplied = false; skipIntroDone = from > 5 * 60_000L
        player.setMediaItem(MediaItem.fromUri(url), from)
        player.prepare()
        player.playWhenReady = true
    }

    fun save() {
        val pos = player.currentPosition
        val dur = player.duration.takeIf { it > 0 } ?: duration
        if (!isSeries) app.catalog.movie(movieId)?.let { app.store.saveMovieProgress(it, pos, dur) }
        val ep = episode
        if (seriesItem != null && ep != null && ep.id.isNotEmpty()) app.store.saveEpisodeProgress(seriesItem, ep, seriesInfo?.next(ep), pos, dur)
    }

    fun creditIfNeeded() {
        if (credited || watchedMs < 10 * 60_000L) return
        credited = true
        val item = (if (!isSeries) app.catalog.movie(movieId) else seriesItem) ?: return
        app.store.creditLike(item.key, app.catalog.categoryOf(item), app.catalog.genresOf(item))
    }

    /** Ce qu'on cherche sur OpenSubtitles / TheIntroDB pour ce qui est lu. Bloquant (hors fil principal). */
    suspend fun subsQuery(): com.faouzi.tv.data.Subs.Query = if (isSeries) {
        val ep = episode
        val info = seriesInfo ?: app.catalog.seriesInfoMerged(req.itemId)
        com.faouzi.tv.data.Subs.Query(false, info?.tmdbId ?: 0, seriesItem?.title.orEmpty(), seriesItem?.yearInt ?: 0, ep?.season ?: 0, ep?.episodeNum ?: 0)
    } else {
        val m = app.catalog.movie(movieId)
        val info = app.catalog.movieInfo(movieId)
        com.faouzi.tv.data.Subs.Query(true, info?.tmdbId ?: 0, m?.title.orEmpty(), m?.yearInt ?: 0)
    }

    /** Affiche le sous-titre téléchargé n° [index] de la liste (texte au-dessus de la vidéo). */
    fun useSub(key: String, index: Int, manual: Boolean) {
        val st = app.store
        val c = extCands.getOrNull(index) ?: run { if (manual) nav.toast = "Pas d'autre sous-titre français"; return }
        subSearching = true
        coScope.launch {
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val f = com.faouzi.tv.data.Subs.download(java.io.File(context.filesDir, "subs"), st.subsKey, st.subsUser, st.subsPass, c)
                    Result.success(com.faouzi.tv.util.Srt.parse(String(f.readBytes(), Charsets.UTF_8)))
                } catch (e: Exception) { Result.failure(e) }
            }
            subSearching = false
            if (mediaKey() != key) return@launch // entre-temps : autre épisode / autre version
            val cues = res.getOrNull()
            if (cues.isNullOrEmpty()) {
                nav.toast = (res.exceptionOrNull() as? com.faouzi.tv.data.Subs.Error)?.message ?: "Sous-titre illisible"
                return@launch
            }
            extCues = cues; extSubFor = key; extIndex = index; subOffset = st.subOffset(key)
            // Les sous-titres de la vidéo sont coupés (pas de double affichage)
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(MC.TRACK_TYPE_TEXT, true).build()
            nav.toast = "Sous-titres français ajoutés" + (if (c.exact) " (faits pour cette vidéo)" else "") +
                (if (extCands.size > 1) " · ${index + 1}/${extCands.size}" else "")
        }
    }

    /**
     * Sous-titres français sur OpenSubtitles pour le film / l'épisode en cours : d'abord ceux faits pour ce fichier
     * précis (empreinte de la vidéo), sinon les plus téléchargés. [manual] : demandé depuis le menu Sous-titres.
     */
    fun fetchSubs(manual: Boolean) {
        val st = app.store
        if (!st.subsReady) {
            if (manual) nav.toast = "Active d'abord Réglages › Sous-titres français pour la VO (OpenSubtitles)"
            return
        }
        if (subSearching) return
        val key = mediaKey().ifEmpty { return }
        subTriedFor = key
        subSearching = true
        if (manual) nav.toast = "Recherche de sous-titres français…"
        val url = urlFor()
        coScope.launch {
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val q = subsQuery()
                    val hash = url?.let { com.faouzi.tv.data.Subs.hashOf(it) }
                    Result.success(com.faouzi.tv.data.Subs.candidates(st.subsKey, q, hash))
                } catch (e: Exception) { Result.failure(e) }
            }
            subSearching = false
            if (mediaKey() != key) return@launch
            val list = res.getOrNull()
            when {
                !list.isNullOrEmpty() -> { extCands = list; useSub(key, 0, manual) }
                res.isFailure -> if (manual || res.exceptionOrNull() is com.faouzi.tv.data.Subs.Error)
                    nav.toast = (res.exceptionOrNull() as? com.faouzi.tv.data.Subs.Error)?.message ?: "Pas de connexion à OpenSubtitles"
                manual -> nav.toast = "Aucun sous-titre français trouvé sur OpenSubtitles"
            }
        }
    }

    /** Avance (−) ou retarde (+) les sous-titres téléchargés, retenu pour cet épisode / ce film. */
    fun shiftSubs(deltaMs: Long) {
        subOffset += deltaMs
        app.store.setSubOffset(extSubFor, subOffset)
    }

    /** Fin d'une partie de saga : on enchaîne sur la partie suivante (autre série ou film), comme un épisode. */
    fun playSagaNext() {
        val (next, _) = sagaNext ?: return
        val d = player.duration.takeIf { it > 0 } ?: duration
        val cur = episode
        if (seriesItem != null && cur != null && cur.id.isNotEmpty()) app.store.saveEpisodeProgress(seriesItem, cur, null, d, d)
        if (!isSeries) app.catalog.movie(movieId)?.let { app.store.saveMovieProgress(it, d, d) }
        nav.replaceTop(Screen.Player(next))
    }

    fun playNext(auto: Boolean = false) {
        val n = nextEp ?: return playSagaNext()
        if (auto && System.currentTimeMillis() - lastInteraction > 20 * 60_000L) autoNextCount++ else if (!auto) autoNextCount = 0
        val cur = episode
        if (seriesItem != null && cur != null) {
            val d = player.duration.takeIf { it > 0 } ?: duration
            app.store.saveEpisodeProgress(seriesItem, cur, n, d, d)
        }
        episode = n
        nextCancelled = false; countdown = -1; watchedMs = 0; credited = false
        position = 0; duration = 0
        start(0)
    }

    fun showControls() {
        controls = true
        lastInteraction = System.currentTimeMillis()
    }

    fun hideControls() {
        controls = false; trackMenu = null
        try { rootFr.requestFocus() } catch (_: Exception) { }
    }

    /** Avance / recul : on cumule tant que la touche est maintenue, puis on saute. */
    fun handleSeek(e: KeyEvent): Boolean {
        val code = e.nativeKeyEvent.keyCode
        val dir = when (code) {
            AKeyEvent.KEYCODE_DPAD_LEFT, AKeyEvent.KEYCODE_MEDIA_REWIND -> -1
            AKeyEvent.KEYCODE_DPAD_RIGHT, AKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> 1
            else -> return false
        }
        if (e.type == KeyEventType.KeyDown) {
            val rc = e.nativeKeyEvent.repeatCount
            val step = when {
                code == AKeyEvent.KEYCODE_MEDIA_REWIND || code == AKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> 30_000L
                rc > 12 -> 60_000L
                rc > 4 -> 30_000L
                else -> 10_000L
            }
            val base = seekTarget ?: player.currentPosition
            val max = (player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE) - 2_000
            seekTarget = (base + dir * step).coerceIn(0L, max.coerceAtLeast(0L))
            showControls()
        } else if (e.type == KeyEventType.KeyUp) {
            seekTarget?.let { player.seekTo(it) }
            seekTarget = null
        }
        return true
    }

    fun togglePlay() {
        if (ended) { start(0); return }
        player.playWhenReady = !player.playWhenReady
        showControls()
    }

    // ---- Initialisation ----
    LaunchedEffect(Unit) {
        app.live.stop()
        seriesItem?.let { app.store.markSeriesSeen(it) }
        NightMode.apply(player.audioSessionId, app.store.nightMode)
        start(req.startMs)
        delay(80)
        try { rootFr.requestFocus() } catch (_: Exception) { }
        if (isSeries && seriesInfo == null) {
            seriesInfo = app.catalog.seriesInfoMerged(req.itemId)
        }
        // compléter l'épisode (titre, durée…) depuis la fiche
        seriesInfo?.episodes?.firstOrNull { it.id == req.episodeId }?.let { full -> if (episode?.id == full.id) episode = full }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    retries = 0; error = null
                    if (!isSeries) {
                        // Cette version marche : on s'en souvient si elle remplace une version en panne
                        app.store.clearFallback(movieId)
                        if (autoSwitched && movieId != req.itemId) app.store.setFallback(req.itemId, movieId)
                    }
                }
                if (state == Player.STATE_ENDED) ended = true
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }

            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                audioTracks = tracks.groups.filter { it.type == MC.TRACK_TYPE_AUDIO }.sumOf { g -> (0 until g.length).count { g.isTrackSupported(it) } }
                if (langApplied || tracks.groups.isEmpty()) return
                langApplied = true
                val sid = if (isSeries) req.itemId else 0
                val prefAudio = if (isSeries) app.store.seriesTrack(sid, "audio") else null
                val prefText = if (isSeries) app.store.seriesTrack(sid, "text") else null
                applyDefaultLanguages(player, tracks, prefAudio, prefText)
                matchFrameRate(context, tracks)
                // Sous-titres téléchargés : on les affiche (on les a ajoutés exprès)
                if (extCues != null && extSubFor == mediaKey()) {
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(MC.TRACK_TYPE_TEXT, true).build()
                } else if (prefText != "off" && subTriedFor != mediaKey() && needsFrenchSubs(tracks, currentLang())) {
                    // VO sans piste française (ni audio, ni sous-titres) : on en cherche sur OpenSubtitles
                    fetchSubs(manual = false)
                }
            }

            override fun onPlayerError(e: PlaybackException) {
                val (kind, http) = com.faouzi.tv.player.classifyError(e)
                val permanent = com.faouzi.tv.util.ProviderErrors.isPermanent(kind, http)
                if (!permanent && retries < 4) {
                    // Relance après 1, 2, 4 puis 8 s : une micro-coupure ou une connexion pas encore libérée passe
                    retries++
                    val pos = player.currentPosition
                    val wait = com.faouzi.tv.util.ProviderErrors.retryDelayMs(retries)
                    error = "Coupure… nouvelle tentative dans ${wait / 1000} s ($retries/4)"
                    retryJob?.cancel()
                    retryJob = coScope.launch {
                        kotlinx.coroutines.delay(wait)
                        player.prepare()
                        player.seekTo(pos)
                        player.playWhenReady = true
                    }
                } else {
                    // Film : on essaie automatiquement une autre version (VF, VOSTFR, 4K…)
                    val cur = if (!isSeries) app.catalog.movie(movieId) else null
                    val alt = cur?.let { app.catalog.versionsOf(it).firstOrNull { v -> v.id !in triedVersions } }
                    if (alt != null) {
                        triedVersions += alt.id
                        val pos = player.currentPosition
                        movieId = alt.id; retries = 0; autoSwitched = true
                        nav.toast = "Version indisponible, essai de la version ${versionName(alt)}"
                        start(pos)
                    } else {
                        error = com.faouzi.tv.util.ProviderErrors.message(kind, http)
                        fatal = true
                        controls = false
                    }
                }
            }
        }
        player.addListener(listener)
        onDispose {
            NightMode.release()
            resetFrameRate(context)
            retryJob?.cancel()
            save()
            player.removeListener(listener)
            player.release()
        }
    }

    // Pause quand l'app passe en arrière-plan
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, ev ->
            if (ev == Lifecycle.Event.ON_STOP) { save(); player.playWhenReady = false }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    // Boucle : position, sauvegarde, apprentissage, épisode suivant
    LaunchedEffect(Unit) {
        var tick = 0
        while (true) {
            delay(500)
            position = player.currentPosition
            if (player.duration > 0) duration = player.duration
            if (player.isPlaying) { watchedMs += 500; creditIfNeeded() }
            tick++
            if (tick % 20 == 0 && player.isPlaying) save()
            if (controls && trackMenu == null && seekTarget == null && player.isPlaying &&
                System.currentTimeMillis() - lastInteraction > 5000
            ) hideControls()
            // Épisode suivant : compte à rebours dans les 20 dernières secondes
            val upcoming = seriesInfo?.let { i -> episode?.let { i.next(it) } }
            if ((upcoming != null || sagaNext != null) && !nextCancelled && duration > 60_000 && countdown < 0 && duration - position in 1..20_000) {
                countdown = 10
            }
        }
    }
    LaunchedEffect(countdown >= 0) {
        if (countdown < 0) return@LaunchedEffect
        delay(100)
        try { nextFr.requestFocus() } catch (_: Exception) { }
        while (countdown > 0) { delay(1000); if (countdown > 0) countdown-- }
        if (countdown == 0 && !nextCancelled) playNext(auto = true)
    }
    LaunchedEffect(autoNextCount) {
        if (autoNextCount >= 3) { player.playWhenReady = false; stillWatching = true; delay(100); try { stillFr.requestFocus() } catch (_: Exception) { } }
    }
    LaunchedEffect(ended) {
        if (!ended) return@LaunchedEffect
        if ((nextEp != null || sagaNext != null) && !nextCancelled) playNext(auto = true)
        else { save(); nav.pop() }
    }

    // Dernier épisode de la série (ou film) d'une saga : on prépare la partie suivante
    LaunchedEffect(episode?.id, seriesInfo != null, movieId) {
        sagaNext = null
        if (isSeries) {
            val info = seriesInfo ?: return@LaunchedEffect
            val ep = episode ?: return@LaunchedEffect
            if (info.episodes.none { it.id == ep.id } || info.next(ep) != null) return@LaunchedEffect
        }
        val cur = (if (isSeries) seriesItem else app.catalog.movie(movieId)) ?: return@LaunchedEffect
        val nxt = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            try { app.home.sagaNext(cur) } catch (_: Exception) { null }
        } ?: return@LaunchedEffect
        sagaNext = if (nxt.type == ContentType.MOVIE) {
            PlayRequest(ContentType.MOVIE, nxt.id, nxt.ext, 0) to "${nxt.title} (film)"
        } else {
            val info = try { app.catalog.cachedSeriesInfo(nxt.id) ?: app.catalog.seriesInfoMerged(nxt.id) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
            val first = info?.let { sagaEpisodes(it).firstOrNull() } ?: return@LaunchedEffect
            PlayRequest(ContentType.SERIES, nxt.id, first.ext, 0, first.id, first.season, first.episodeNum, first.title) to "${nxt.title} · ${first.label}"
        }
    }

    // Générique de l'épisode (TheIntroDB) : chargé une fois par épisode
    val epKey = if (isSeries) mediaKey() else ""
    LaunchedEffect(epKey) {
        if (epKey.isEmpty() || introFor == epKey) return@LaunchedEffect
        intro = null
        val q = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { subsQuery() }
        val seg = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.faouzi.tv.data.Intro.of(q.tmdbId, q.season, q.episode) }
        if (mediaKey() == epKey) { intro = seg; introFor = epKey }
    }
    val introSeg = intro?.takeIf { introFor == epKey }
    // Bouton seulement quand le vrai générique est connu (TheIntroDB) : pendant le générique (10 s max), il saute à
    // sa fin. Générique inconnu : pas de bouton (choix de Faouzi : il apparaissait au mauvais moment).
    val inIntro = introSeg != null && position in introSeg.startMs..(introSeg.endMs - 3_000L)
    val showSkip = isSeries && !skipIntroDone && !controls && countdown < 0 && trackMenu == null && !fatal && inIntro
    val showSkipNow = showSkip
    LaunchedEffect(showSkip) { if (showSkip) { delay(10_000); skipIntroDone = true } }
    var skipFocused by remember { mutableStateOf(false) }

    BackHandler {
        when {
            skipFocused -> try { rootFr.requestFocus() } catch (_: Exception) { }
            trackMenu != null -> { trackMenu = null; showControls(); try { seekFr.requestFocus() } catch (_: Exception) { } }
            countdown >= 0 -> { nextCancelled = true; countdown = -1; hideControls() }
            controls -> hideControls()
            else -> { save(); nav.pop() }
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .onPreviewKeyEvent { lastInteraction = System.currentTimeMillis(); false }
            .focusRequester(rootFr)
            .onKeyEvent { e ->
                val code = e.nativeKeyEvent.keyCode
                // Quand un menu est ouvert, les flèches servent à s'y déplacer
                if (controls || trackMenu != null || countdown >= 0 || stillWatching || fatal) return@onKeyEvent false
                // « Passer l'intro » : visible mais sans voler le focus ; ↓ le sélectionne, OK reste « pause »
                if (showSkipNow && code == AKeyEvent.KEYCODE_DPAD_DOWN) {
                    if (e.type == KeyEventType.KeyDown) try { skipFr.requestFocus() } catch (_: Exception) { }
                    return@onKeyEvent true
                }
                if (handleSeek(e)) {
                    try { seekFr.requestFocus() } catch (_: Exception) { }
                    return@onKeyEvent true
                }
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (code) {
                    AKeyEvent.KEYCODE_DPAD_CENTER, AKeyEvent.KEYCODE_ENTER, AKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                    AKeyEvent.KEYCODE_MEDIA_PLAY, AKeyEvent.KEYCODE_MEDIA_PAUSE -> {
                        togglePlay(); try { seekFr.requestFocus() } catch (_: Exception) { }; true
                    }
                    AKeyEvent.KEYCODE_DPAD_DOWN -> { showControls(); focusAsk = 2; focusSeq++; true }
                    AKeyEvent.KEYCODE_DPAD_UP, AKeyEvent.KEYCODE_MENU -> { showControls(); focusAsk = 1; focusSeq++; true }
                    else -> false
                }
            }
            .focusable(),
    ) {
        VideoSurface(player, Modifier.fillMaxSize(), app.store.subtitleScale)
        // Sous-titres téléchargés, dessinés par l'appli (position relue 10 fois par seconde)
        val cues = extCues?.takeIf { extSubFor == mediaKey() }
        if (cues != null) {
            val cueText by androidx.compose.runtime.produceState<String?>(null, cues, subOffset) {
                while (true) { value = com.faouzi.tv.util.Srt.at(cues, player.currentPosition - subOffset); delay(100) }
            }
            cueText?.let { t ->
                Text(
                    t, color = Color.White, fontSize = (26 * app.store.subtitleScale).sp, lineHeight = (32 * app.store.subtitleScale).sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color.Black, androidx.compose.ui.geometry.Offset(2f, 2f), 6f)),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(start = 80.dp, end = 80.dp, bottom = if (controls) 170.dp else 48.dp)
                        .background(Color(0x66000000), RoundedCornerShape(4.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }

        if (buffering && error == null) {
            Text("Chargement…", color = C.text, fontSize = 16.sp, modifier = Modifier.align(Alignment.Center).background(Color(0x88000000), RoundedCornerShape(8.dp)).padding(12.dp))
        }
        error?.let {
            Column(
                Modifier.align(Alignment.Center).background(Color(0xCC000000), RoundedCornerShape(8.dp)).padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(it, color = C.text, fontSize = 16.sp)
                if (fatal) {
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvButton("Réessayer", {
                            retries = 0; triedVersions.clear(); triedVersions += movieId
                            start(player.currentPosition.coerceAtLeast(0L))
                            try { rootFr.requestFocus() } catch (_: Exception) { }
                        }, Modifier.focusRequester(retryFr), primary = true)
                        TvButton("Retour", { save(); nav.pop() })
                    }
                    LaunchedEffect(Unit) { delay(80); try { retryFr.requestFocus() } catch (_: Exception) { } }
                }
            }
        }

        if (controls) {
            LaunchedEffect(focusSeq) {
                if (focusAsk == 0) return@LaunchedEffect
                // La barre vient d'apparaître : on redemande le focus à chaque image jusqu'à ce qu'il soit pris
                // (une seule demande pouvait partir avant que les boutons soient prêts, il fallait alors OK)
                val wantButtons = focusAsk == 2
                for (attempt in 0 until 20) {
                    androidx.compose.runtime.withFrameNanos { }
                    if (if (wantButtons) buttonsFocused else seekFocused) break
                    try { (if (wantButtons) buttonsFr else seekFr).requestFocus() } catch (_: Exception) { }
                }
                focusAsk = 0
            }
            // Titre en haut
            Column(
                Modifier.align(Alignment.TopStart).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                    .padding(horizontal = 48.dp, vertical = 24.dp)
            ) {
                Text(title, color = C.text, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotEmpty()) Text(subtitle, color = C.dim, fontSize = 15.sp, maxLines = 1)
            }
            // Barre en bas
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD000000))))
                    .padding(horizontal = 48.dp, vertical = 24.dp)
            ) {
                val shownPos = seekTarget ?: position
                SeekBar(
                    fraction = if (duration > 0) shownPos.toFloat() / duration else 0f,
                    modifier = Modifier.focusRequester(seekFr).onFocusChanged { seekFocused = it.hasFocus }.onKeyEvent { e ->
                        if (handleSeek(e)) return@onKeyEvent true
                        val c = e.nativeKeyEvent.keyCode
                        if (e.type == KeyEventType.KeyDown && (c == AKeyEvent.KEYCODE_DPAD_CENTER || c == AKeyEvent.KEYCODE_ENTER || c == AKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)) {
                            togglePlay(); true
                        } else false
                    },
                )
                Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Text(formatTime(shownPos), color = C.text, fontSize = 13.sp)
                    Spacer(Modifier.weight(1f))
                    Text(if (duration > 0) "-" + formatTime(duration - shownPos) else "", color = C.dim, fontSize = 13.sp)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvButton(if (playing) "❚❚  Pause" else "▶  Lecture", { togglePlay() }, Modifier.focusRequester(buttonsFr).onFocusChanged { buttonsFocused = it.hasFocus })
                    // Une seule option « Langue » : pistes audio de la vidéo + autres versions du fournisseur (films)
                    if (audioTracks > 1 || versions.size > 1) TvButton("Langue ›", { trackMenu = MC.TRACK_TYPE_AUDIO })
                    TvButton("Sous-titres", { trackMenu = MC.TRACK_TYPE_TEXT })
                    TvButton("Vitesse ${if (speed == 1f) "1" else speed.toString().replace('.', ',')}×", {
                        speed = when (speed) { 1f -> 1.25f; 1.25f -> 1.5f; 1.5f -> 0.75f; else -> 1f }
                        player.setPlaybackSpeed(speed)
                    })
                    if (nextEp != null) TvButton("Épisode suivant ›", { playNext() })
                    else if (sagaNext != null) TvButton("Suite de la saga ›", { playNext() })
                    var night by remember { mutableStateOf(app.store.nightMode) }
                    TvButton(if (night) "Mode nuit ✓" else "Mode nuit", {
                        night = !night; app.store.nightMode = night
                        NightMode.apply(player.audioSessionId, night)
                        nav.toast = if (night) "Mode nuit : son compressé, dialogues plus audibles" else "Mode nuit désactivé"
                        showControls()
                    })
                }
                Text("← → : reculer / avancer (maintenir pour aller plus vite)", color = C.dim, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
            }
        } else if (!playing && !buffering && error == null && !ended) {
            Text("❚❚", color = C.text, fontSize = 40.sp, modifier = Modifier.align(Alignment.Center))
        }

        fun switchVersion(v: com.faouzi.tv.data.VodItem) {
            if (v.id == movieId) return
            val pos = player.currentPosition
            triedVersions += v.id
            movieId = v.id; retries = 0; autoSwitched = false
            nav.toast = "Version ${versionName(v)}"
            start(pos)
        }
        if (trackMenu == VERSION_MENU) {
            fun close() { trackMenu = null; showControls(); try { seekFr.requestFocus() } catch (_: Exception) { } }
            VersionMenu(versions, movieId, Modifier.align(Alignment.CenterEnd), onChosen = { v ->
                if (v.id != movieId) {
                    val pos = player.currentPosition
                    triedVersions += v.id
                    movieId = v.id; retries = 0; autoSwitched = false
                    nav.toast = "Version ${versionName(v)}"
                    start(pos)
                }
                close()
            })
        } else trackMenu?.let { type ->
            TrackMenu(type, player, Modifier.align(Alignment.CenterEnd), onChosen = { kind, value ->
                if (isSeries) app.store.setSeriesTrack(req.itemId, kind, value)
                if (kind == "text") { extCues = null; extSubFor = "" } // autre piste choisie : plus de sous-titres Internet
            }, onSearch = if (type == MC.TRACK_TYPE_TEXT && !(extCues != null && extSubFor == mediaKey())) ({ fetchSubs(manual = true) }) else null,
                extra = if (type == MC.TRACK_TYPE_TEXT && extCues != null && extSubFor == mediaKey()) listOf(
                    TrackChoice("✓  Français · Internet" + if (extCands.size > 1) " (${extIndex + 1}/${extCands.size})" else "", true) {},
                    TrackChoice("Décalage : " + (if (subOffset == 0L) "aucun" else (if (subOffset > 0) "+" else "") + String.format(java.util.Locale.FRANCE, "%.1f s", subOffset / 1000.0)), false, keep = true) {},
                    TrackChoice("⏪  Sous-titres plus tôt (−0,5 s)", false, keep = true) { shiftSubs(-500) },
                    TrackChoice("⏩  Sous-titres plus tard (+0,5 s)", false, keep = true) { shiftSubs(500) },
                    TrackChoice("🔄  Autre sous-titre", false) { useSub(extSubFor, (extIndex + 1) % extCands.size.coerceAtLeast(1), manual = true) },
                    TrackChoice("Retirer ces sous-titres", false) { extCues = null; extSubFor = "" },
                ) else emptyList(),
                after = if (type == MC.TRACK_TYPE_AUDIO && versions.size > 1) {
                    listOf(TrackChoice("Autres versions du film :", false, keep = true) {}) +
                        versions.filter { it.id != movieId }.map { v ->
                            val cat = app.catalog.categoryOf(v)?.name?.take(26)
                            TrackChoice("     " + listOfNotNull(versionName(v), cat).joinToString("  ·  "), false) { switchVersion(v) }
                        }
                } else emptyList()) { trackMenu = null; showControls(); try { seekFr.requestFocus() } catch (_: Exception) { } }
        }

        // « Passer l'intro » (épisodes, pendant les 5 premières minutes)
        if (showSkip) {
            Column(Modifier.align(Alignment.BottomEnd).padding(48.dp), horizontalAlignment = Alignment.End) {
                TvButton("Passer l'intro  ⏭", {
                    introSeg?.let { player.seekTo(it.endMs) }; skipIntroDone = true
                    try { rootFr.requestFocus() } catch (_: Exception) { }
                }, Modifier.focusRequester(skipFr).onFocusChanged { skipFocused = it.isFocused }.onKeyEvent { e ->
                    // ↑ ou Retour : on revient à la vidéo sans sauter l'intro
                    if (e.nativeKeyEvent.keyCode == AKeyEvent.KEYCODE_DPAD_UP) {
                        if (e.type == KeyEventType.KeyDown) try { rootFr.requestFocus() } catch (_: Exception) { }
                        true
                    } else false
                }, primary = true)
                Text("↓ puis OK pour passer", color = C.dim, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
        LaunchedEffect(showSkip) { if (!showSkip) skipFocused = false; if (!showSkip && !controls && trackMenu == null && countdown < 0) try { rootFr.requestFocus() } catch (_: Exception) { } }

        if (stillWatching) {
            Box(Modifier.fillMaxSize().background(Color(0xDD000000)), contentAlignment = Alignment.Center) {
                Column(Modifier.focusTrap(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Tu regardes toujours « $title » ?", color = C.text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvButton("Continuer", {
                            stillWatching = false; autoNextCount = 0; lastInteraction = System.currentTimeMillis()
                            player.playWhenReady = true; try { rootFr.requestFocus() } catch (_: Exception) { }
                        }, Modifier.focusRequester(stillFr), primary = true)
                        TvButton("Quitter", { save(); nav.pop() })
                    }
                }
            }
        }

        val upNext = nextEp?.let { "${it.label} · ${it.title}" } ?: sagaNext?.second
        if (countdown >= 0 && upNext != null) {
            Column(
                Modifier.align(Alignment.BottomEnd).padding(48.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xEE1A1A22)).padding(20.dp)
            ) {
                Text((if (nextEp != null) "Épisode suivant" else "Suite de la saga") + " dans $countdown s", color = C.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(upNext, color = C.dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(320.dp).padding(top = 4.dp, bottom = 12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvButton("▶  Lire maintenant", { playNext() }, Modifier.focusRequester(nextFr), primary = true)
                    TvButton("Annuler", { nextCancelled = true; countdown = -1; hideControls() })
                }
            }
        }
    }
}

@Composable
private fun SeekBar(fraction: Float, modifier: Modifier) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    Box(
        modifier.fillMaxWidth().height(18.dp).focusable(interactionSource = src),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(if (focused) 6.dp else 4.dp).background(Color(0x55FFFFFF), RoundedCornerShape(3.dp)))
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(if (focused) 6.dp else 4.dp).background(C.accent, RoundedCornerShape(3.dp)))
        Row(Modifier.fillMaxWidth()) {
            Spacer(Modifier.fillMaxWidth(fraction.coerceIn(0f, 0.99f)))
            Box(
                Modifier.width(if (focused) 16.dp else 0.dp).height(16.dp).clip(RoundedCornerShape(8.dp)).background(C.text)
                    .border(0.dp, Color.Transparent, RoundedCornerShape(8.dp))
            )
        }
    }
}

@Composable
private fun TrackMenu(type: Int, player: Player, modifier: Modifier, onChosen: (String, String) -> Unit, onSearch: (() -> Unit)? = null, extra: List<TrackChoice> = emptyList(), after: List<TrackChoice> = emptyList(), onClose: () -> Unit) {
    val choices = remember(type) {
        val out = ArrayList<TrackChoice>()
        val groups = player.currentTracks.groups.filter { it.type == type }
        if (type == MC.TRACK_TYPE_TEXT) {
            val off = player.trackSelectionParameters.disabledTrackTypes.contains(MC.TRACK_TYPE_TEXT) || groups.none { it.isSelected }
            out += TrackChoice("Désactivés", off) {
                onChosen("text", "off")
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(MC.TRACK_TYPE_TEXT, true).build()
            }
        }
        groups.forEach { g ->
            for (i in 0 until g.length) {
                if (!g.isTrackSupported(i)) continue
                val f = g.getTrackFormat(i)
                val lang = f.language?.takeIf { it != "und" }?.let { Locale(it).getDisplayLanguage(Locale.FRENCH).replaceFirstChar { c -> c.uppercase() } }
                val extra = listOfNotNull(
                    f.label,
                    f.channelCount.takeIf { it > 0 && type == MC.TRACK_TYPE_AUDIO }?.let { if (it >= 6) "5.1" else if (it == 2) "Stéréo" else "$it can." },
                    f.sampleMimeType?.substringAfter('/')?.uppercase()?.takeIf { type == MC.TRACK_TYPE_AUDIO },
                ).joinToString(" · ")
                val label = listOfNotNull(lang, extra.ifBlank { null }).joinToString(" — ").ifBlank { "Piste ${out.size + 1}" }
                val selected = g.isTrackSelected(i) && !(type == MC.TRACK_TYPE_TEXT && player.trackSelectionParameters.disabledTrackTypes.contains(MC.TRACK_TYPE_TEXT))
                out += TrackChoice(label, selected) {
                    f.language?.takeIf { it != "und" }?.let { onChosen(if (type == MC.TRACK_TYPE_AUDIO) "audio" else "text", it) }
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(type, false)
                        .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i))
                        .build()
                }
            }
        }
        // Pas de bons sous-titres ? On en cherche en français sur OpenSubtitles
        if (onSearch != null) out += TrackChoice("🔎  Chercher en français sur Internet", false) { onSearch() }
        out
    }.let { extra + it + after }
    val firstFr = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(50); try { firstFr.requestFocus() } catch (_: Exception) { } }
    Column(
        modifier.width(360.dp).fillMaxHeight().background(Color(0xEE111116)).padding(24.dp).focusTrap()
    ) {
        Text(if (type == MC.TRACK_TYPE_AUDIO) "Langue" else "Sous-titres", color = C.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        if (choices.isEmpty()) Text("Aucune piste disponible.", color = C.dim, fontSize = 14.sp)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(choices) { idx, c ->
                TvButton(
                    (if (c.selected) "✓  " else "     ") + c.label,
                    { c.apply(); if (!c.keep) onClose() },
                    Modifier.fillMaxWidth().let { if (idx == 0) it.focusRequester(firstFr) else it },
                    selected = c.selected,
                )
            }
        }
    }
}

private const val VERSION_MENU = -1

/** Toutes les versions du film (VF, VO, VOSTFR, 4K…) avec la catégorie du fournisseur : on choisit directement. */
@Composable
private fun VersionMenu(versions: List<com.faouzi.tv.data.VodItem>, currentId: Int, modifier: Modifier, onChosen: (com.faouzi.tv.data.VodItem) -> Unit) {
    val app = FaouziApp.instance
    val firstFr = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(50); try { firstFr.requestFocus() } catch (_: Exception) { } }
    Column(modifier.width(420.dp).fillMaxHeight().background(Color(0xEE111116)).padding(24.dp).focusTrap()) {
        Text("Version", color = C.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        val start = versions.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(versions) { idx, v ->
                val sel = v.id == currentId
                val cat = app.catalog.categoryOf(v)?.name?.take(30)
                val label = listOfNotNull(versionName(v), cat).joinToString("  ·  ")
                TvButton((if (sel) "✓  " else "     ") + label, { onChosen(v) },
                    Modifier.fillMaxWidth().let { if (idx == start) it.focusRequester(firstFr) else it }, selected = sel)
            }
        }
    }
}

/**
 * Faut-il des sous-titres français téléchargés ? Oui pour une VO sans piste française (ni audio, ni sous-titres).
 * Jamais pour une version VF, VOSTFR (sous-titres déjà dans l'image) ou multi. Si la langue de la version est
 * inconnue, seulement si l'audio est marqué dans une autre langue que le français.
 */
private fun needsFrenchSubs(tracks: androidx.media3.common.Tracks, itemLang: String): Boolean {
    if (itemLang in setOf("FR", "VOSTFR", "MULTI")) return false
    var foreignAudio = false
    for (g in tracks.groups) for (i in 0 until g.length) {
        val f = g.getTrackFormat(i)
        if ((g.type == MC.TRACK_TYPE_AUDIO || g.type == MC.TRACK_TYPE_TEXT) && (sameLang(f.language, "fr") || f.label?.contains("fran", true) == true)) return false
        if (g.type == MC.TRACK_TYPE_AUDIO && f.language != null && f.language != "und") foreignAudio = true
    }
    return foreignAudio || (itemLang.isNotEmpty() && itemLang != "4K")
}

/** Même langue (« fr », « fre », « fra », « fr-FR »… sont équivalents). */
private fun sameLang(a: String?, b: String?): Boolean {
    if (a == null || b == null) return false
    fun base(x: String) = x.lowercase().substringBefore('-').substringBefore('_').let {
        when (it) { "fre", "fra" -> "fr"; "eng" -> "en"; "ger", "deu" -> "de"; "spa" -> "es"; "ita" -> "it"; "ara" -> "ar"; else -> it }
    }
    return base(a) == base(b)
}

/**
 * Choix mémorisé pour la série s'il existe ; sinon audio en français si disponible,
 * sinon VO avec sous-titres français (s'il y en a).
 */
private fun applyDefaultLanguages(player: Player, tracks: androidx.media3.common.Tracks, prefAudio: String? = null, prefText: String? = null) {
    fun isFr(l: String?) = l != null && (l.startsWith("fr", true) || l.equals("fre", true) || l.equals("fra", true))
    fun find(type: Int, test: (androidx.media3.common.Format) -> Boolean): Pair<androidx.media3.common.Tracks.Group, Int>? {
        for (g in tracks.groups) if (g.type == type) for (i in 0 until g.length) {
            if (g.isTrackSupported(i) && test(g.getTrackFormat(i))) return g to i
        }
        return null
    }
    val b = player.trackSelectionParameters.buildUpon()
    // 1. Choix mémorisé pour cette série
    val savedAudio = prefAudio?.let { p -> find(MC.TRACK_TYPE_AUDIO) { sameLang(it.language, p) } }
    if (savedAudio != null || prefText != null) {
        savedAudio?.let { b.setOverrideForType(TrackSelectionOverride(it.first.mediaTrackGroup, it.second)) }
        when (prefText) {
            null -> {}
            "off" -> b.setTrackTypeDisabled(MC.TRACK_TYPE_TEXT, true)
            else -> find(MC.TRACK_TYPE_TEXT) { sameLang(it.language, prefText) }?.let {
                b.setTrackTypeDisabled(MC.TRACK_TYPE_TEXT, false)
                b.setOverrideForType(TrackSelectionOverride(it.first.mediaTrackGroup, it.second))
            }
        }
        if (savedAudio != null) { player.trackSelectionParameters = b.build(); return }
    }
    // 2. Par défaut : VF, sinon VO + sous-titres FR
    val audio = tracks.groups.filter { it.type == MC.TRACK_TYPE_AUDIO }
    // Piste française de France d'abord (pas la québécoise « fr-CA » / « VFQ »)
    fun quebec(f: androidx.media3.common.Format) = f.language?.lowercase()?.replace('_', '-') == "fr-ca" || f.label?.let { com.faouzi.tv.data.Tags.isQuebec(it) } == true
    val frAudio = find(MC.TRACK_TYPE_AUDIO) { isFr(it.language ?: it.label) && !quebec(it) } ?: find(MC.TRACK_TYPE_AUDIO) { isFr(it.language ?: it.label) }
    if (frAudio != null) {
        b.setOverrideForType(TrackSelectionOverride(frAudio.first.mediaTrackGroup, frAudio.second))
        if (prefText == null) b.setTrackTypeDisabled(MC.TRACK_TYPE_TEXT, true)
    } else if (prefText == null) {
        val audioLang = audio.firstOrNull { it.isSelected }?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it).language } }
        val frText = find(MC.TRACK_TYPE_TEXT) { isFr(it.language ?: it.label) }
        if (frText != null && audioLang != null && audioLang != "und") {
            b.setTrackTypeDisabled(MC.TRACK_TYPE_TEXT, false)
            b.setOverrideForType(TrackSelectionOverride(frText.first.mediaTrackGroup, frText.second))
        }
    }
    player.trackSelectionParameters = b.build()
}

/** Bascule l'écran à la fréquence du film (24p…) si la Fire TV le permet. Rien ne change si la fréquence est inconnue. */
private fun matchFrameRate(context: android.content.Context, tracks: androidx.media3.common.Tracks) {
    if (android.os.Build.VERSION.SDK_INT < 23) return
    val activity = context as? android.app.Activity ?: return
    try {
        var fps = -1f
        for (g in tracks.groups) if (g.type == MC.TRACK_TYPE_VIDEO) for (i in 0 until g.length) {
            if (g.isTrackSelected(i)) fps = g.getTrackFormat(i).frameRate
        }
        if (fps <= 0f) return
        @Suppress("DEPRECATION") val display = activity.windowManager.defaultDisplay
        fun conv(m: android.view.Display.Mode) = com.faouzi.tv.util.FrameRate.Mode(m.modeId, m.physicalWidth, m.physicalHeight, m.refreshRate)
        val id = com.faouzi.tv.util.FrameRate.pick(display.supportedModes.map { conv(it) }, conv(display.mode), fps) ?: return
        val w = activity.window
        w.attributes = w.attributes.apply { preferredDisplayModeId = id }
    } catch (_: Exception) { }
}

/** Rend la main à la Fire TV pour le mode d'affichage (en quittant le lecteur). */
private fun resetFrameRate(context: android.content.Context) {
    if (android.os.Build.VERSION.SDK_INT < 23) return
    val activity = context as? android.app.Activity ?: return
    try {
        val w = activity.window
        if (w.attributes.preferredDisplayModeId != 0) w.attributes = w.attributes.apply { preferredDisplayModeId = 0 }
    } catch (_: Exception) { }
}
