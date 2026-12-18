package io.github.flipcover.controls;

import org.junit.Test;
import static org.junit.Assert.*;

public class LauncherHubGeometryTest {
    @Test public void buttonPagingOnlyReservesPagerStrip() {
        for (float density : new float[]{1, 2, 2.125f, 2.75f}) for (boolean right : new boolean[]{false, true}) {
            var floating = AppLauncherStyle.hubGeometry(748, 620, density, right, false);
            var buttonPaged = AppLauncherStyle.hubGeometry(748, 620, density, right, true);
            assertEquals(floating.bodyHeight(), buttonPaged.bodyHeight()); assertEquals(floating.catalogLeft(), buttonPaged.catalogLeft()); assertEquals(floating.catalogWidth(), buttonPaged.catalogWidth());
            assertEquals(floating.railLeft(), buttonPaged.railLeft()); assertEquals(floating.railListHeight(), buttonPaged.railListHeight()); assertEquals(floating.gridWidth(), buttonPaged.gridWidth()); assertEquals(floating.dockHeight(), buttonPaged.dockHeight());
            assertEquals(buttonPaged.pagerHeight() - floating.pagerHeight(), floating.gridHeight() - buttonPaged.gridHeight());
            assertEquals(620, buttonPaged.bodyHeight() + buttonPaged.dockHeight() + 2 * Math.round(AppLauncherStyle.SURFACE_INSET * density));
            assertEquals(748 - Math.round(AppLauncherStyle.SURFACE_INSET * density), buttonPaged.catalogLeft() + buttonPaged.catalogWidth() + (right ? Math.round((AppLauncherStyle.RAIL_WIDTH + AppLauncherStyle.RAIL_GAP) * density) : 0));
        }
    }

    @Test public void expandedAppDrawerUsesTheFormerDockAndHiddenChromeSpace() {
        for (float density : new float[]{1, 2, 2.125f, 2.75f}) for (boolean right : new boolean[]{false, true}) {
            int width = Math.round(360 * density), height = Math.round(748 * density), topSpace = Math.round(12 * density);
            var drawer = AppLauncherStyle.appDrawerGeometry(width, height, density, right, topSpace);
            assertEquals(0, drawer.dockHeight());
            assertEquals(0, drawer.headerHeight());
            assertEquals(0, drawer.summaryHeight());
            assertEquals(0, drawer.pagerHeight());
            assertEquals(height - topSpace, drawer.bodyHeight());
            assertEquals(drawer.bodyHeight(), drawer.gridHeight());
            assertEquals(topSpace, drawer.bodyTop());
            assertEquals(height, drawer.bodyTop() + drawer.bodyHeight());
        }
    }
    @Test public void narrowHostHasNoNegativeBodyOrGridSizes() {
        var small = AppLauncherStyle.hubGeometry(20, 20, 2, false, true);
        assertEquals(0, small.bodyHeight()); assertEquals(0, small.gridWidth()); assertEquals(0, small.gridHeight()); assertEquals(0, small.railListHeight());
    }
}
