package io.github.flipcover.controls;

import org.junit.Test;
import static org.junit.Assert.*;

public class DisplaysTest {
    @Test public void physicalCoverModePassesButSamsungAdjustedSizeWouldRejectIt() {
        assertTrue(Displays.coverSize(748, 720));
        assertTrue(Displays.coverSize(720, 748));
        assertFalse(Displays.coverSize(1496, 1440));
        assertFalse(Displays.coverSize(1440, 1496));
    }
    @Test public void autoSelectionAcceptsAValidCoverWithoutNameOrCutoutHints() {
        assertEquals(0, Displays.selectionScore("Display 2", false, Display.TYPE_UNKNOWN));
        assertEquals(1, Displays.selectionScore("Built-in display", false, Display.TYPE_UNKNOWN));
        assertEquals(2, Displays.selectionScore("Display 2", true, Display.TYPE_UNKNOWN));
        assertEquals(3, Displays.selectionScore("Cover display", true, Display.TYPE_UNKNOWN));
        assertEquals(4, Displays.selectionScore("Display 2", false, Display.TYPE_BUILT_IN));
        assertEquals(6, Displays.selectionScore("Display 2", true, Display.TYPE_BUILT_IN));
        assertTrue(Displays.selectionScore("Display 2", false, Display.TYPE_BUILT_IN)
                > Displays.selectionScore("External display", true, Display.TYPE_HDMI));
    }
    @Test public void identifyingPhysicalModesRetainsPhoneAndLargeScreenExclusion() {
        assertFalse(Displays.coverSize(1080, 1920));
        assertFalse(Displays.coverSize(1080, 2640));
        assertFalse(Displays.coverSize(1920, 1080));
        assertFalse(Displays.coverSize(2000, 2000));
        assertFalse(Displays.coverSize(0, 720));
    }
}
