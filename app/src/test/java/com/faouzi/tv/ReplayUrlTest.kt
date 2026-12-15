package com.faouzi.tv

import com.faouzi.tv.util.ReplayUrl
import org.junit.Assert.assertEquals
import org.junit.Test

class ReplayUrlTest {
    @Test fun adresseDuReplay() {
        val start = 1_700_000_000_000L
        assertEquals(
            "http://exemple.tv:80/timeshift/u/p/90/2026-12-15:20-05/123.ts",
            ReplayUrl.build("http://exemple.tv:80/", "u", "p", 123, "2026-12-15 20:05:00", start, start + 90 * 60_000L),
        )
        assertEquals(1, ReplayUrl.minutes(start, start))
        assertEquals(31, ReplayUrl.minutes(start, start + 30 * 60_000L + 1))
    }
}
