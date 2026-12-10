package com.faouzi.tv.player;
import org.junit.Test;
import static org.junit.Assert.*;
public class LiveAccessPolicyTest {
    @Test public void httpAuthRefusalIsNotATransientError() {
        assertTrue(LiveAccessPolicy.refused(401));
        assertTrue(LiveAccessPolicy.refused(403));
        assertFalse(LiveAccessPolicy.refused(0));
        assertFalse(LiveAccessPolicy.refused(404));
        assertFalse(LiveAccessPolicy.refused(503));
        assertNotNull(LiveAccessPolicy.message(403));
    }
}
