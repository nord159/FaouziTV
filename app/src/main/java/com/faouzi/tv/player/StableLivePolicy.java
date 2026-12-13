package com.faouzi.tv.player;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Garde-fous purs du Direct stabilisé ; les valeurs Media3 inconnues restent inconnues. */
final class StableLivePolicy {
    static final long TARGET_MS = 90_000L;
    static final long NO_SEEK = -1L;
    private static final long EDGE_GUARD_MS = 2_000L;
    private static final long MIN_CORRECTION_MS = 8_000L;
    private static final long MIN_FUTURE_BUFFER_MS = 4_000L;
    private static final long SKIP_MS = 1_000L;
    private static final long MIN_OFFSET_FOR_SKIP_MS = 30_000L;

    private StableLivePolicy() {}

    private static final List<String> HLS_FIRST = Collections.unmodifiableList(Arrays.asList("m3u8", "ts"));
    private static final List<String> TS_FIRST = Collections.unmodifiableList(Arrays.asList("ts", "m3u8"));
    private static final List<String> HLS = Collections.singletonList("m3u8");
    private static final List<String> TS = Collections.singletonList("ts");

    static List<String> formats(String preference, boolean stableLive) {
        if ("hls".equals(preference)) return HLS;
        if ("ts".equals(preference)) return TS;
        return stableLive ? HLS_FIRST : TS_FIRST;
    }

    /**
     * Corrige au plus une fois un point de départ HLS imposé par la playlist. Ne va pas vers
     * le bord du direct, ne sort pas de la fenêtre réelle et ne suppose pas de timestamps.
     */
    static long initialBackSeek(long position, long duration, long measuredOffset, boolean seekable) {
        if (!seekable || !validPosition(position, duration) ||
                measuredOffset < 0 || measuredOffset > TARGET_MS - MIN_CORRECTION_MS) return NO_SEEK;
        long dst = Math.max(EDGE_GUARD_MS, position - (TARGET_MS - measuredOffset));
        return position - dst >= MIN_CORRECTION_MS ? dst : NO_SEEK;
    }

    /** Un seul petit saut vers de la vidéo déjà chargée avant de reconnecter une variante. */
    static long inBufferSeek(long position, long duration, long buffered, long measuredOffset, boolean seekable) {
        if (!seekable || !validPosition(position, duration) ||
                measuredOffset < MIN_OFFSET_FOR_SKIP_MS || buffered < position ||
                buffered - position < MIN_FUTURE_BUFFER_MS || duration - position < SKIP_MS + EDGE_GUARD_MS) {
            return NO_SEEK;
        }
        return position + SKIP_MS;
    }

    static boolean shortWindow(long position, long measuredOffset) {
        return position >= 0 && measuredOffset >= 0 && measuredOffset < TARGET_MS - MIN_CORRECTION_MS &&
                position < TARGET_MS - MIN_CORRECTION_MS - measuredOffset;
    }

    private static boolean validPosition(long position, long duration) {
        return position >= 0 && duration > EDGE_GUARD_MS && position <= duration;
    }
}
