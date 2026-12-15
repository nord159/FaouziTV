package com.faouzi.tv

import com.faouzi.tv.util.VideoFormat
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoFormatTest {
    @Test fun cycleEtValeurs() {
        assertEquals(VideoFormat.ZOOM, VideoFormat.next(VideoFormat.ORIGINAL))
        assertEquals(VideoFormat.STRETCH, VideoFormat.next(VideoFormat.ZOOM))
        assertEquals(VideoFormat.ORIGINAL, VideoFormat.next(VideoFormat.STRETCH))
        assertEquals(VideoFormat.ORIGINAL, VideoFormat.clamp(9))
        assertEquals(0, VideoFormat.resizeMode(VideoFormat.ORIGINAL)) // RESIZE_MODE_FIT
        assertEquals(4, VideoFormat.resizeMode(VideoFormat.ZOOM))     // RESIZE_MODE_ZOOM
        assertEquals(3, VideoFormat.resizeMode(VideoFormat.STRETCH))  // RESIZE_MODE_FILL
    }
}
