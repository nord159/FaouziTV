package com.faouzi.tv.player;

import org.junit.Test;
import static org.junit.Assert.*;
import static com.faouzi.tv.player.LiveRecoveryMonitor.Problem.*;

public class LiveRecoveryMonitorTest {
    private final LiveRecoveryMonitor monitor = new LiveRecoveryMonitor();
    private final Object decoder = new Object();

    @Test public void absentCountersCannotProveAFreezeButFirstFrameCanStall() {
        for (long t = 0; t <= 30_000; t += 1_000) {
            assertEquals(NONE, monitor.sample(t, true, false, true, null, 0));
        }
        for (long t = 31_000; t < 43_000; t += 1_000) {
            assertEquals(NONE, monitor.sample(t, true, false, true, decoder, 1));
        }
        assertEquals(STALLED_START, monitor.sample(43_000, true, false, true, decoder, 1));
        assertEquals(NONE, monitor.sample(44_000, true, false, true, decoder, 2));
    }

    @Test public void increasingDecoderCountKeepsPlaybackRunning() {
        for (int i = 1; i < 30; i++) {
            assertEquals(NONE, monitor.sample(i * 1_000L, true, false, true, decoder, i * 25));
        }
    }

    @Test public void genuineFreezeNeedsTimeAndRepeatedSamples() {
        assertEquals(NONE, monitor.sample(0, true, false, true, decoder, 1));
        assertEquals(NONE, monitor.sample(1_000, true, false, true, decoder, 26));
        assertEquals(NONE, monitor.sample(9_000, true, false, true, decoder, 26));
        assertEquals(NONE, monitor.sample(10_000, true, false, true, decoder, 26));
        assertEquals(FROZEN_VIDEO, monitor.sample(11_000, true, false, true, decoder, 26));
        assertEquals(NONE, monitor.sample(12_000, true, false, true, decoder, 27));
    }

    @Test public void freshVideoRequiredToClearExhaustedRecovery() {
        monitor.sample(0, true, false, true, decoder, 10);
        assertFalse(monitor.hasRecentVideo(0));
        monitor.sample(1_000, true, false, true, decoder, 35);
        assertTrue(monitor.hasRecentVideo(1_000));
        monitor.sample(9_000, true, false, true, decoder, 35);
        assertFalse(monitor.hasRecentVideo(9_000));
        monitor.sample(10_000, true, false, true, decoder, 60);
        assertTrue(monitor.hasRecentVideo(10_000));
        monitor.sample(10_100, false, false, false, decoder, 60);
        assertFalse(monitor.hasRecentVideo(10_100));
    }

    @Test public void decoderReplacementResetAndPauseDoNotCarryOldEvidence() {
        monitor.sample(0, true, false, true, decoder, 40);
        monitor.sample(1_000, true, false, true, decoder, 80);
        assertEquals(NONE, monitor.sample(9_000, true, false, true, new Object(), 12));
        monitor.sample(10_000, true, false, true, decoder, 81);
        monitor.sample(11_000, true, false, true, decoder, 99);
        assertEquals(NONE, monitor.sample(20_000, true, false, true, decoder, 2));
        assertEquals(NONE, monitor.sample(30_000, false, true, false, decoder, 2));
        assertEquals(NONE, monitor.sample(45_000, true, false, true, decoder, 2));
    }

    @Test public void bufferingMustBeContinuousAndWorksBeforeFirstVideoFrame() {
        assertEquals(NONE, monitor.sample(0, true, true, false, null, 0));
        assertEquals(NONE, monitor.sample(5_000, true, true, false, null, 0));
        assertEquals(NONE, monitor.sample(6_000, true, false, false, null, 0));
        assertEquals(NONE, monitor.sample(10_000, true, true, false, null, 0));
        assertEquals(NONE, monitor.sample(15_000, true, true, false, null, 0));
        assertEquals(NONE, monitor.sample(21_999, true, true, false, null, 0));
        assertEquals(STALLED_BUFFER, monitor.sample(22_000, true, true, false, null, 0));
    }

    @Test public void remembersOnlyFreshContinuousNinetySecondsOfVideo() {
        monitor.sample(0, true, false, true, decoder, 20);
        for (int i = 1; i <= 90; i++) {
            monitor.sample(i * 1_000L, true, false, true, decoder, 20 + i * 25);
        }
        assertFalse(monitor.hasStableVideo(90_000));
        monitor.sample(91_000, true, false, true, decoder, 2_295);
        assertTrue(monitor.hasStableVideo(91_000));
        assertFalse(monitor.hasStableVideo(94_000));
        monitor.sample(94_000, true, false, true, decoder, 2_370);
        assertFalse(monitor.hasStableVideo(94_000));
        monitor.sample(95_000, true, true, false, null, 0);
        assertFalse(monitor.hasStableVideo(95_000));
    }

    @Test public void sourceChangesShareBudgetUntilWindowExpiresOrUserChangesChannel() {
        assertTrue(monitor.takeAttempt(0));
        monitor.resetObservation();
        assertTrue(monitor.takeAttempt(5_000));
        assertTrue(monitor.takeAttempt(10_000));
        assertFalse(monitor.takeAttempt(119_999));
        assertTrue(monitor.takeAttempt(120_000));
        assertFalse(monitor.takeAttempt(120_001));
        monitor.resetForChannel();
        assertTrue(monitor.takeAttempt(120_001));
    }
}
