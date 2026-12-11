package com.faouzi.tv.player;

/** Distingue son actif sans première image et gel après le début du rendu. */
final class LiveFirstPicture {
    private long since = -1;
    private boolean hadVideo;

    void reset() {
        since = -1;
        hadVideo = false;
    }

    boolean sample(long now, boolean readyAndPlaying, boolean audioSelected, int rendered) {
        if (readyAndPlaying && rendered > 0) hadVideo = true;
        if (!readyAndPlaying || !audioSelected || hadVideo) {
            since = -1;
            return false;
        }
        if (since < 0 || now < since) since = now;
        return now - since >= 12_000;
    }
}
