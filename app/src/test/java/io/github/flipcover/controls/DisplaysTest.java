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
        assertEquals(0, Displays.selectionScore("Display 2", false));
        assertEquals(1, Displays.selectionScore("Built-in display", false));
        assertEquals(2, Displays.selectionScore("Display 2", true));
        assertEquals(3, Displays.selectionScore("Cover display", true));
    }
    @Test public void identifyingPhysicalModesRetainsPhoneAndLargeScreenExclusion() {
        assertFalse(Displays.coverSize(1080, 1920));
        assertFalse(Displays.coverSize(1080, 2640));
        assertFalse(Displays.coverSize(1920, 1080));
        assertFalse(Displays.coverSize(2000, 2000));
        assertFalse(Displays.coverSize(0, 720));
    }
    @Test public void automaticSelectionRejectsAmbiguousTopCandidates() {
        assertEquals(0, Displays.uniqueBestIndex(new int[]{0}));
        assertEquals(1, Displays.uniqueBestIndex(new int[]{0, 3, 1}));
        assertEquals(-1, Displays.uniqueBestIndex(new int[]{2, 2}));
        assertEquals(-1, Displays.uniqueBestIndex(new int[]{0, 1, 1, 0}));
        assertEquals(2, Displays.uniqueBestIndex(new int[]{1, 2, 3, 2}));
    }

}

    @Test public void automaticSelectionRejectsAmbiguousTopCandidates() {
        assertEquals(0, Displays.uniqueBestIndex(new int[]{0}));
        assertEquals(1, Displays.uniqueBestIndex(new int[]{0, 3, 1}));
        assertEquals(-1, Displays.uniqueBestIndex(new int[]{2, 2}));
        assertEquals(-1, Displays.uniqueBestIndex(new int[]{0, 1, 1, 0}));
        assertEquals(2, Displays.uniqueBestIndex(new int[]{1, 2, 3, 2}));
    }
