package com.faouzi.tv.phone

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.faouzi.tv.FaouziApp
import com.faouzi.tv.data.ContentType
import com.faouzi.tv.data.Episode
import com.faouzi.tv.data.XtreamApi

/** Lecteur plein écran (film, épisode ou chaîne) avec les commandes tactiles de Media3. */
@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    private lateinit var player: ExoPlayer
    private lateinit var view: PlayerView
    private lateinit var info: TextView
    private val app get() = FaouziApp.instance

    private var kind = KIND_MOVIE
    private var itemId = 0
    private var episode: Episode? = null
    private var liveIds: IntArray = IntArray(0)
    private var liveIndex = 0
    private var liveFormat = 0 // 0 = TS, 1 = HLS (bascule si le flux ne démarre pas)
    private var retries = 0

    @SuppressLint("SetTextI18n")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        kind = intent.getIntExtra(EXTRA_KIND, KIND_MOVIE)
        itemId = intent.getIntExtra(EXTRA_ID, 0)
        liveIds = intent.getIntArrayExtra(EXTRA_LIVE_LIST) ?: intArrayOf(itemId)
        liveIndex = liveIds.indexOf(itemId).coerceAtLeast(0)
        val epId = intent.getStringExtra(EXTRA_EPISODE)
        if (kind == KIND_EPISODE) episode = app.catalog.cachedSeriesInfo(itemId)?.episodes?.firstOrNull { it.id == epId }

        player = createPlayer(this, live = kind == KIND_LIVE)
        view = PlayerView(this).apply {
            setBackgroundColor(Color.BLACK)
            this.player = this@PlayerActivity.player
            setShowSubtitleButton(true)
            setShowNextButton(kind != KIND_MOVIE)
            setShowPreviousButton(kind == KIND_LIVE)
            setShowFastForwardButton(kind != KIND_LIVE)
            setShowRewindButton(kind != KIND_LIVE)
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            controllerShowTimeoutMs = 3500
            setFullscreenButtonClickListener { toggleZoom() }
        }
        info = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 16f
            setShadowLayer(6f, 0f, 0f, Color.BLACK)
            setPadding(48, 32, 48, 32)
        }
        val root = FrameLayout(this)
        root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(info, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START))
        setContentView(root)
        view.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v -> info.visibility = v })

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) retries = 0
                if (state == Player.STATE_ENDED) onEnded()
            }
            override fun onPlayerError(error: PlaybackException) = onError(error)
        })
        // Boutons « suivant / précédent » de Media3 : chaîne ou épisode suivant
        view.player = object : androidx.media3.common.ForwardingPlayer(player) {
            override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
                .add(Player.COMMAND_SEEK_TO_NEXT).add(Player.COMMAND_SEEK_TO_PREVIOUS)
                .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM).add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM).build()
            override fun isCommandAvailable(command: Int) =
                command == Player.COMMAND_SEEK_TO_NEXT || command == Player.COMMAND_SEEK_TO_PREVIOUS ||
                    command == Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM || command == Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM ||
                    super.isCommandAvailable(command)
            override fun seekToNext() = next(+1)
            override fun seekToNextMediaItem() = next(+1)
            override fun seekToPrevious() { if (kind == KIND_LIVE) next(-1) else super.seekToPrevious() }
            override fun seekToPreviousMediaItem() { if (kind == KIND_LIVE) next(-1) else super.seekToPreviousMediaItem() }
        }
        start(intent.getLongExtra(EXTRA_START, 0L))
    }

    private var zoom = false
    private fun toggleZoom() {
        zoom = !zoom
        view.resizeMode = if (zoom) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
    }

    private fun api(): XtreamApi? = app.catalog.api

    private fun start(from: Long) {
        val api = api() ?: run { finish(); return }
        val item: MediaItem = when (kind) {
            KIND_LIVE -> {
                val id = liveIds.getOrElse(liveIndex) { itemId }
                val ch = app.catalog.channel(id)
                info.text = ch?.let { (if (it.num > 0) "${it.num}  " else "") + it.name } ?: ""
                app.live.current = ch
                if (ch != null) { app.store.addRecentChannel(ch.id); app.store.lastLiveChannel = ch.id }
                val ext = if (liveFormat == 0) "ts" else "m3u8"
                MediaItem.Builder().setUri(api.liveUrl(id, ext))
                    .setMimeType(if (ext == "m3u8") MimeTypes.APPLICATION_M3U8 else MimeTypes.VIDEO_MP2T)
                    .setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setMinPlaybackSpeed(1f).setMaxPlaybackSpeed(1f).build())
                    .build()
            }
            KIND_EPISODE -> {
                val ep = episode ?: run { finish(); return }
                val series = app.catalog.seriesItem(itemId)
                info.text = listOfNotNull(series?.title, ep.label + (ep.title.takeIf { it.isNotBlank() && series?.title?.let { t -> it.contains(t, true) } != true }?.let { " · $it" } ?: "")).joinToString("\n")
                MediaItem.fromUri(api.episodeUrl(ep.id, ep.ext))
            }
            else -> {
                val m = app.catalog.movie(itemId)
                info.text = m?.title ?: ""
                MediaItem.fromUri(api.movieUrl(itemId, m?.ext ?: "mp4"))
            }
        }
        player.setMediaItem(item, from)
        player.prepare()
        player.playWhenReady = true
    }

    private fun next(step: Int) {
        save()
        when (kind) {
            KIND_LIVE -> {
                if (liveIds.size <= 1) return
                liveIndex = (liveIndex + step + liveIds.size) % liveIds.size
                liveFormat = 0; retries = 0
                start(0)
                view.showController()
            }
            KIND_EPISODE -> {
                val ep = episode ?: return
                val nxt = app.catalog.cachedSeriesInfo(itemId)?.next(ep) ?: return
                episode = nxt
                start(0)
            }
        }
    }

    private fun onEnded() {
        if (kind == KIND_EPISODE && episode?.let { app.catalog.cachedSeriesInfo(itemId)?.next(it) } != null) next(+1)
        else if (kind != KIND_LIVE) { save(); finish() }
        else start(0) // un flux direct qui « se termine » : on le relance
    }

    private fun onError(e: PlaybackException) {
        if (kind == KIND_LIVE && retries < 4) {
            retries++
            // TS puis HLS, puis on réessaie : les flux du fournisseur coupent parfois au démarrage
            liveFormat = if (liveFormat == 0) 1 else 0
            view.postDelayed({ start(0) }, 800)
            return
        }
        if (kind != KIND_LIVE && retries < 2) {
            retries++
            val pos = player.currentPosition
            view.postDelayed({ start(pos) }, 1000)
            return
        }
        info.text = "Lecture impossible : ${e.errorCodeName}\nTouche Retour pour revenir"
        view.showController()
    }

    private fun save() {
        if (kind == KIND_LIVE) return
        val pos = player.currentPosition
        val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return
        if (kind == KIND_MOVIE) app.catalog.movie(itemId)?.let { app.store.saveMovieProgress(it, pos, dur) }
        else {
            val s = app.catalog.seriesItem(itemId) ?: return
            val ep = episode ?: return
            app.store.saveEpisodeProgress(s, ep, app.catalog.cachedSeriesInfo(itemId)?.next(ep), pos, dur)
        }
    }

    override fun onPause() {
        super.onPause()
        save()
        player.pause()
    }

    override fun onResume() {
        super.onResume()
        if (kind == KIND_LIVE && player.playbackState != Player.STATE_IDLE) {
            // Le direct reprend au direct (pas en différé)
            player.seekToDefaultPosition()
        }
        player.playWhenReady = true
    }

    override fun onDestroy() {
        if (kind == KIND_LIVE) app.live.current = null
        player.release()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_KIND = "kind"
        const val EXTRA_ID = "id"
        const val EXTRA_EPISODE = "episode"
        const val EXTRA_START = "start"
        const val EXTRA_LIVE_LIST = "liveList"
        const val KIND_MOVIE = 0
        const val KIND_EPISODE = 1
        const val KIND_LIVE = 2

        fun movie(ctx: Context, id: Int, from: Long = 0L) = ctx.startActivity(
            Intent(ctx, PlayerActivity::class.java).putExtra(EXTRA_KIND, KIND_MOVIE).putExtra(EXTRA_ID, id).putExtra(EXTRA_START, from))

        fun episode(ctx: Context, seriesId: Int, episodeId: String, from: Long = 0L) = ctx.startActivity(
            Intent(ctx, PlayerActivity::class.java).putExtra(EXTRA_KIND, KIND_EPISODE).putExtra(EXTRA_ID, seriesId)
                .putExtra(EXTRA_EPISODE, episodeId).putExtra(EXTRA_START, from))

        fun live(ctx: Context, id: Int, list: List<Int>) = ctx.startActivity(
            Intent(ctx, PlayerActivity::class.java).putExtra(EXTRA_KIND, KIND_LIVE).putExtra(EXTRA_ID, id)
                .putExtra(EXTRA_LIVE_LIST, list.take(400).toIntArray()))

        fun createPlayer(context: Context, live: Boolean): ExoPlayer {
            val http = DefaultHttpDataSource.Factory()
                .setUserAgent(XtreamApi.USER_AGENT)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(15_000)
                .setReadTimeoutMs(20_000)
            val extractors = DefaultExtractorsFactory()
                .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS)
                .setConstantBitrateSeekingEnabled(true)
            val loadControl = if (live) DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 50_000, 2_500, 5_000).build()
            else DefaultLoadControl.Builder().setBufferDurationsMs(20_000, 60_000, 2_500, 5_000).build()
            // FFmpeg seulement si le téléphone ne sait pas décoder la piste (DTS, TrueHD…)
            val renderers = DefaultRenderersFactory(context).setEnableDecoderFallback(true)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            return ExoPlayer.Builder(context, renderers)
                .setMediaSourceFactory(DefaultMediaSourceFactory(http, extractors))
                .setLoadControl(loadControl)
                .setSeekBackIncrementMs(10_000)
                .setSeekForwardIncrementMs(10_000)
                .build()
        }
    }
}
