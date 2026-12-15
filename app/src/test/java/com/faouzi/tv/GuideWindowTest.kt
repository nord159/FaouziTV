package com.faouzi.tv

import com.faouzi.tv.data.EpgEntry
import com.faouzi.tv.util.GuideWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideWindowTest {
    private val h = 3600_000L

    @Test fun fenetreEtCases() {
        val now = 1_765_000_000_000L
        val w = GuideWindow.of(now)
        assertTrue(w.start <= now && now - w.start < GuideWindow.HALF_HOUR)
        assertEquals(3 * h, w.end - w.start)
        assertEquals(6, w.marks().size)
        assertEquals(0f, w.fraction(w.start - h), 0f)
        assertEquals(0.5f, w.fraction(w.start + 90 * 60_000L), 0.001f)
        val epg = listOf(
            EpgEntry("avant", "", w.start - 2 * h, w.start - h),
            EpgEntry("en cours", "", w.start - 10 * 60_000L, w.start + h),
            EpgEntry("doublon", "", w.start + 30 * 60_000L, w.start + 2 * h),
            EpgEntry("ensuite", "", w.start + h, w.start + 2 * h),
            EpgEntry("après", "", w.end, w.end + h),
        )
        assertEquals(listOf("en cours", "ensuite"), w.visible(epg).map { it.title })
    }
}
