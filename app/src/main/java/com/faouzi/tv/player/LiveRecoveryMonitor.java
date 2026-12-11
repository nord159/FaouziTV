package com.faouzi.tv.player;

import java.util.ArrayDeque;

/** Détection indépendante du matériel ; un compteur vidéo absent ou non éprouvé est indéterminé. */
final class LiveRecoveryMonitor {
    enum Problem { NONE, FROZEN_VIDEO, STALLED_BUFFER, STALLED_START }
    private static final long START_MS = 12_000L;
    private static final long FREEZE_MS = 8_000L;
    private static final int MIN_STALE_SAMPLES = 3;
    private static final long BUFFER_MS = 12_000L;
    private static final int MIN_BUFFER_SAMPLES = 3;
    private static final long STABLE_MS = 90_000L;
    private static final long FRESH_MS = 2_500L;
    private static final long WINDOW_MS = 120_000L;
    private static final int MAX_ATTEMPTS = 3;

    private final ArrayDeque<Long> attempts = new ArrayDeque<>();
    private Object decoder;
    private int rendered;
    private long videoProgressAt;
    private int staleSamples;
    private long stableSince = -1;
    private long bufferSince = -1;
    private int bufferSamples;

    void resetForChannel() {
        attempts.clear();
        resetObservation();
    }

    /** À appeler au changement de source, sans réinitialiser le plafond des tentatives. */
    void resetObservation() {
        clearVideo();
        bufferSince = -1;
        bufferSamples = 0;
    }

    private void clearVideo() {
        decoder = null;
        rendered = 0;
        videoProgressAt = 0;
        staleSamples = 0;
        stableSince = -1;
    }

    Problem sample(long now, boolean live, boolean buffering, boolean playingVideo,
            Object decoderId, int renderedFrames) {
        if (!live) {
            resetObservation();
            return Problem.NONE;
        }
        if (buffering) {
            clearVideo();
            if (bufferSince < 0) bufferSince = now;
            bufferSamples++;
            return bufferSamples >= MIN_BUFFER_SAMPLES && now - bufferSince >= BUFFER_MS
                    ? Problem.STALLED_BUFFER : Problem.NONE;
        }
        bufferSince = -1;
        bufferSamples = 0;
        if (!playingVideo || decoderId == null || renderedFrames <= 0) {
            clearVideo();
            return Problem.NONE;
        }
        if (decoder != decoderId || renderedFrames < rendered) {
            clearVideo();
            decoder = decoderId;
            rendered = renderedFrames;
            videoProgressAt = now;
            return Problem.NONE;
        }
        if (renderedFrames > rendered) {
            if (stableSince < 0 || now - videoProgressAt > FRESH_MS) stableSince = now;
            rendered = renderedFrames;
            videoProgressAt = now;
            staleSamples = 0;
            return Problem.NONE;
        }
        staleSamples++;
        if (staleSamples < MIN_STALE_SAMPLES) return Problem.NONE;
        if (stableSince < 0) {
            // Le premier échantillon prouve qu’une image a été produite, mais pas la continuité.
            return now - videoProgressAt >= START_MS ? Problem.STALLED_START : Problem.NONE;
        }
        return now - videoProgressAt >= FREEZE_MS ? Problem.FROZEN_VIDEO : Problem.NONE;
    }

    /** Récompenser seulement une vraie progression vidéo, continue et encore récente. */
    boolean hasStableVideo(long now) {
        return stableSince >= 0 && now - stableSince >= STABLE_MS && now - videoProgressAt <= FRESH_MS;
    }

    boolean hasRecentVideo(long now) {
        return stableSince >= 0 && now - videoProgressAt <= FRESH_MS;
    }

    /** Une seule limite pour basculer ou remettre en route le flux. */
    boolean takeAttempt(long now) {
        while (!attempts.isEmpty() && now - attempts.peekFirst() >= WINDOW_MS) attempts.removeFirst();
        if (attempts.size() >= MAX_ATTEMPTS) return false;
        attempts.addLast(now);
        return true;
    }
}
