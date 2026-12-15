package com.faouzi.tv.util

import com.faouzi.tv.data.EpgEntry

/** Fenêtre de temps de la grille des programmes : de la demi-heure en cours à 3 heures plus tard (fonctions pures, testées). */
class GuideWindow(val start: Long, val end: Long) {
    /** Position d'un instant dans la fenêtre, de 0 (début) à 1 (fin). */
    fun fraction(ms: Long): Float = ((ms - start).toFloat() / (end - start)).coerceIn(0f, 1f)

    /** Repères toutes les 30 minutes (sauf la fin). */
    fun marks(): List<Long> = (start until end step HALF_HOUR).toList()

    /** Émissions qui passent au moins en partie dans la fenêtre, dans l'ordre, sans chevauchement. */
    fun visible(epg: List<EpgEntry>): List<EpgEntry> {
        val out = ArrayList<EpgEntry>()
        for (e in epg.sortedBy { it.start }) {
            if (e.end <= start || e.start >= end || e.end <= e.start) continue
            if (out.isNotEmpty() && e.start < out.last().end) continue
            out += e
        }
        return out
    }

    companion object {
        const val HALF_HOUR = 30 * 60_000L
        const val SPAN = 3 * 3600_000L

        fun of(now: Long): GuideWindow {
            val tz = java.util.TimeZone.getDefault().getOffset(now)
            val start = (now + tz) / HALF_HOUR * HALF_HOUR - tz
            return GuideWindow(start, start + SPAN)
        }
    }
}
