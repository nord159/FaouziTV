package com.faouzi.tv.player;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;
import static com.faouzi.tv.player.StableLivePolicy.*;

public class StableLivePolicyTest {
    @Test public void autoPrefersFireTvTsAndKeepsHlsInReserve() {
        assertEquals(Arrays.asList("ts", "m3u8"), formats("auto", false));
        assertEquals(Arrays.asList("m3u8", "ts"), formats("auto", true));
    }

    @Test public void explicitModesNeverFallback() {
        for (boolean stable : new boolean[] {false, true}) {
            assertEquals(Collections.singletonList("ts"), formats("ts", stable));
            assertEquals(Collections.singletonList("m3u8"), formats("hls", stable));
        }
    }

    @Test public void initialCorrectionUsesRealClockAndExistingWindowOnly() {
        assertEquals(110_000L, initialBackSeek(190_000, 210_000, 10_000, true));
        assertEquals(2_000L, initialBackSeek(20_000, 24_000, 4_000, true));
        assertEquals(NO_SEEK, initialBackSeek(3_000, 10_000, 4_000, true));
        assertEquals(NO_SEEK, initialBackSeek(190_000, 210_000, -9223372036854775807L, true));
        assertEquals(NO_SEEK, initialBackSeek(190_000, 210_000, 10_000, false));
    }

    @Test public void doesNotCorrectNearTargetOrSeekForward() {
        assertEquals(NO_SEEK, initialBackSeek(130_000, 220_000, 84_000, true));
        assertEquals(NO_SEEK, initialBackSeek(105_000, 210_000, 99_000, true));
        assertEquals(NO_SEEK, initialBackSeek(5_000, -1, 15_000, true));
    }

    @Test public void localRecoveryNeverSeeksBeyondLoadedSpaceOrNearLiveEdge() {
        assertEquals(41_000L, inBufferSeek(40_000, 130_000, 70_000, 90_000, true));
        assertEquals(NO_SEEK, inBufferSeek(40_000, 130_000, 42_000, 90_000, true));
        assertEquals(NO_SEEK, inBufferSeek(40_000, 130_000, 70_000, 25_000, true));
        assertEquals(NO_SEEK, inBufferSeek(40_000, 42_000, 70_000, 90_000, true));
        assertEquals(NO_SEEK, inBufferSeek(40_000, 130_000, 70_000, -1, true));
        assertEquals(NO_SEEK, inBufferSeek(40_000, 130_000, 70_000, 90_000, false));
    }

    @Test public void shortWindowUsesMeasuredHistoryNotTheRequestedTarget() {
        assertTrue(shortWindow(4_000, 17_000));
        assertFalse(shortWindow(96_000, 20_000));
        assertFalse(shortWindow(0, 89_000));
        assertFalse(shortWindow(200_000, -1));
    }
}
