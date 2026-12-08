package com.faouzi.tv.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import com.faouzi.tv.data.XtreamApi

object Players {
    @OptIn(UnstableApi::class)
    fun extractors(): DefaultExtractorsFactory = DefaultExtractorsFactory()
        .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS)
        .setConstantBitrateSeekingEnabled(true)

    @OptIn(UnstableApi::class)
    fun create(context: Context, live: Boolean): ExoPlayer {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(XtreamApi.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        val extractors = extractors()
        val loadControl = if (live) {
            // Copie de NORDINE : plus de réserve avant de lancer / relancer l'image (moins de saccades et de coupures,
            // le changement de chaîne prend ~1 s de plus)
            DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 50_000, 3_000, 6_000).build()
        } else {
            DefaultLoadControl.Builder().setBufferDurationsMs(20_000, 60_000, 2_500, 5_000).build()
        }
        // EXTENSION_RENDERER_MODE_ON : FFmpeg ne sert que si la Fire TV ne sait pas décoder la piste (DTS, TrueHD…)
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

/** Classe une erreur Media3 : HTTP (avec son code), réseau, format, ou autre. */
@OptIn(UnstableApi::class)
fun classifyError(e: androidx.media3.common.PlaybackException): Pair<com.faouzi.tv.util.PlayErrorKind, Int?> {
    var c: Throwable? = e
    while (c != null) {
        if (c is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) {
            return com.faouzi.tv.util.PlayErrorKind.HTTP to c.responseCode
        }
        c = c.cause
    }
    val code = e.errorCode
    return when {
        code == androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> com.faouzi.tv.util.PlayErrorKind.HTTP to null
        code in 2000..2999 -> com.faouzi.tv.util.PlayErrorKind.NETWORK to null
        code in 4000..4999 -> com.faouzi.tv.util.PlayErrorKind.FORMAT to null // décodeur absent (DTS…)
        else -> com.faouzi.tv.util.PlayErrorKind.OTHER to null
    }
}
