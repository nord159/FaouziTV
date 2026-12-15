package com.faouzi.tv.util

/** Format de l'image choisi par l'utilisateur (fonctions pures, testées). */
object VideoFormat {
    const val ORIGINAL = 0
    const val ZOOM = 1
    const val STRETCH = 2
    val ALL = listOf(ORIGINAL, ZOOM, STRETCH)

    fun clamp(f: Int) = if (f in ALL) f else ORIGINAL

    fun label(f: Int) = when (clamp(f)) {
        ZOOM -> "Zoom (sans bandes noires)"
        STRETCH -> "Étiré (plein écran)"
        else -> "Origine"
    }

    fun next(f: Int) = ALL[(ALL.indexOf(clamp(f)) + 1) % ALL.size]

    /** Valeur de AspectRatioFrameLayout.resizeMode : FIT = 0, FILL = 3, ZOOM = 4. */
    fun resizeMode(f: Int) = when (clamp(f)) {
        ZOOM -> 4
        STRETCH -> 3
        else -> 0
    }
}
