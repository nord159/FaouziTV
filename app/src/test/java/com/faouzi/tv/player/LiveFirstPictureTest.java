package com.faouzi.tv.player;

import org.junit.Test;
import static org.junit.Assert.*;

public class LiveFirstPictureTest {
    @Test public void activeAudioWithoutImage() {
        LiveFirstPicture m = new LiveFirstPicture();
        assertFalse(m.sample(0,true,true,0));
        assertFalse(m.sample(11999,true,true,0));
        assertTrue(m.sample(12000,true,true,0));
    }
    @Test public void noFalsePositiveDuringBufferingOrPause() {
        LiveFirstPicture m = new LiveFirstPicture();
        m.sample(0,true,true,0);
        assertFalse(m.sample(13000,false,true,0));
        assertFalse(m.sample(13001,true,true,0));
    }
    @Test public void noFalsePositiveOnSilentOrVideoOnlyTrack() {
        LiveFirstPicture m = new LiveFirstPicture();
        assertFalse(m.sample(0,true,false,0));
        assertFalse(m.sample(13000,true,false,0));
    }
    @Test public void firstPictureArrivesThenZapResetsEvidence() {
        LiveFirstPicture m = new LiveFirstPicture();
        m.sample(0,true,true,0);
        assertFalse(m.sample(12000,true,true,3));
        assertFalse(m.sample(40000,true,true,0));
        m.reset();
        assertFalse(m.sample(41000,true,true,0));
        assertTrue(m.sample(53000,true,true,0));
    }
}
