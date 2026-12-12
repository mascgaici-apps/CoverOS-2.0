package io.github.flipcover.controls;

import org.junit.Test;
import static org.junit.Assert.*;

public class AppLauncherStyleTest {
    @Test public void launcherGridDimensionsAreBoundedFromFourThroughEight() {
        assertEquals(4, AppLauncherStyle.clampGridDimension(1));
        assertEquals(4, AppLauncherStyle.clampGridDimension(4));
        assertEquals(6, AppLauncherStyle.clampGridDimension(6));
        assertEquals(8, AppLauncherStyle.clampGridDimension(8));
        assertEquals(8, AppLauncherStyle.clampGridDimension(12));
    }

    @Test public void lastRemainderPixelsStayInsideLastColumnAndRow() {
        assertEquals(5, AppLauncherStyle.cellIndex(999, 1000, 6));
        assertEquals(3, AppLauncherStyle.cellIndex(599, 600, 4));
    }

    @Test public void cellBoundariesAdvanceToNextIndex() {
        assertEquals(0, AppLauncherStyle.cellIndex(165, 1000, 6));
        assertEquals(1, AppLauncherStyle.cellIndex(166, 1000, 6));
        assertEquals(2, AppLauncherStyle.cellIndex(666, 1000, 3));
    }

    @Test public void scrollHitTestingKeepsRowsAcrossRebasedPages() {
        assertEquals(5, AppLauncherStyle.scrollRow(70, -40, 100, 5));
        assertEquals(10, AppLauncherStyle.scrollRow(70, -140, 100, 5));
        assertEquals(0, AppLauncherStyle.scrollRow(10, 0, 100, 5));
        assertEquals(-1, AppLauncherStyle.scrollRow(0, 20, 100, 5));
    }

    @Test public void outOfBoundsCoordinatesAreClamped() {
        assertEquals(0, AppLauncherStyle.cellIndex(-20, 1000, 6));
        assertEquals(5, AppLauncherStyle.cellIndex(1200, 1000, 6));
        assertEquals(0, AppLauncherStyle.cellIndex(100, 0, 6));
        assertEquals(0, AppLauncherStyle.cellIndex(100, 100, 0));
    }
}
