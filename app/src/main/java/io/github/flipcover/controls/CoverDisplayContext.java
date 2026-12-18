package io.github.flipcover.controls;

import android.content.Context;
import android.content.res.Configuration;
import android.view.Display;

/** App-local density correction for the unusually low-density SM-F731 cover panel. */
final class CoverDisplayContext {
    static final int ADAPTED_DENSITY_DPI = 320;
    private CoverDisplayContext() { }

    static int targetDensityDpi(String manufacturer, String model, int displayId,
                                int width, int height, int reportedDensityDpi) {
        if (manufacturer == null || !manufacturer.equalsIgnoreCase("samsung")) return 0;
        if (model == null || !model.toUpperCase(java.util.Locale.ROOT).startsWith("SM-F731")) return 0;
        if (displayId != 1 || reportedDensityDpi <= 0 || reportedDensityDpi > 160) return 0;
        int shortSide = Math.min(width, height), longSide = Math.max(width, height);
        if (shortSide < 680 || shortSide > 780 || longSide < 700 || longSide > 800) return 0;
        if (longSide - shortSide > 100) return 0;
        return ADAPTED_DENSITY_DPI;
    }

    static Context forDisplay(Context base, Display display) {
        Context displayContext = base.createDisplayContext(display);
        int densityDpi = displayContext.getResources().getDisplayMetrics().densityDpi;
        android.graphics.Point physical = SafeAreaManager.physicalSize(display);
        int target = targetDensityDpi(android.os.Build.MANUFACTURER, android.os.Build.MODEL,
                display.getDisplayId(), physical.x, physical.y, densityDpi);
        if (target == 0 || target == densityDpi) return displayContext;
        Configuration override = new Configuration(displayContext.getResources().getConfiguration());
        override.densityDpi = target;
        return displayContext.createConfigurationContext(override);
    }
}
