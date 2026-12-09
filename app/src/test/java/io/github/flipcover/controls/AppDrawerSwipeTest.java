package io.github.flipcover.controls;

import org.junit.Test;
import static org.junit.Assert.*;

public class AppDrawerSwipeTest {
    @Test public void expandsForClearUpwardSwipe() {
        assertTrue(AppDrawerSwipe.shouldExpand(8f, -80f, 12f));
    }

    @Test public void doesNotExpandForDownwardOrShortSwipe() {
        assertFalse(AppDrawerSwipe.shouldExpand(0f, 60f, 12f));
        assertFalse(AppDrawerSwipe.shouldExpand(0f, -8f, 12f));
    }

    @Test public void diagonalSwipeMustBePredominantlyVertical() {
        assertFalse(AppDrawerSwipe.shouldExpand(80f, -60f, 12f));
        assertTrue(AppDrawerSwipe.shouldExpand(30f, -60f, 12f));
    }

    @Test public void horizontalSwipeCancelsDrawerTracking() {
        assertTrue(AppDrawerSwipe.shouldCancelForHorizontal(60f, -20f, 12f));
        assertFalse(AppDrawerSwipe.shouldCancelForHorizontal(8f, -60f, 12f));
    }
}
