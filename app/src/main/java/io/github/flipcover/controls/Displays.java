package io.github.flipcover.controls;

import android.content.Context;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.view.Display;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class Displays {
    public static List<Display> all(Context context) {
        DisplayManager manager = context.getSystemService(DisplayManager.class);
        List<Display> result = new ArrayList<>();
        for (Display display : manager.getDisplays()) result.add(display);
        // Samsung's cover may be addressable but absent from getDisplays while folded.
        for (int id = 1; id <= 12; id++) {
            Display display = manager.getDisplay(id);
            if (display != null && result.stream().noneMatch(d -> d.getDisplayId() == display.getDisplayId())) result.add(display);
        }
        result.sort(Comparator.comparingInt(Display::getDisplayId));
        return result;
    }
    public static Display selected(Context context, Prefs prefs) {
        DisplayManager manager = context.getSystemService(DisplayManager.class);
        if (prefs.displayId() > 0) {
            Display display = manager.getDisplay(prefs.displayId());
            return display != null && display.isValid() ? display : null;
        }
        Display best = null;
        int bestScore = -1;
        boolean ambiguousBest = false;
        for (Display display : all(context)) {
            if (display.getDisplayId() == 0 || !display.isValid() || (display.getFlags() & Display.FLAG_PRIVATE) != 0) continue;
            // Samsung may double getRealSize() inside a compatibility-scaled Activity.
            // Identify hardware by its physical mode, never by an app's adjusted geometry.
            Point mode = SafeAreaManager.physicalSize(display);
            if (!coverSize(mode.x, mode.y)) continue;
            String name = display.getName().toLowerCase(java.util.Locale.ROOT);
            int score = selectionScore(name, SafeAreaManager.cutout(display) != null);
            if (score > bestScore) {
                best = display;
                bestScore = score;
                ambiguousBest = false;
            } else if (score == bestScore) {
                // A same-score external panel may be HDMI/DeX rather than the cover.
                // Never silently launch the cover UI on an arbitrary display.
                ambiguousBest = true;
            }
        }
        return ambiguousBest ? null : best;
    }
    static int selectionScore(String displayName, boolean hasCutout) {
        String name = displayName == null ? "" : displayName.toLowerCase(java.util.Locale.ROOT);
        int score = hasCutout ? 2 : 0;
        if (name.contains("built-in") || name.contains("内置") || name.contains("cover")) score++;
        return score;
    }
    static boolean coverSize(int width, int height) {
        if (width <= 0 || height <= 0) return false;
        float ratio = width / (float) height;
        return ratio >= .7 && ratio <= 1.4 && (long) width * height <= 1_500_000;
    }
    static int uniqueBestIndex(int[] scores) {
        if (scores == null || scores.length == 0) return -1;
        int best = Integer.MIN_VALUE;
        int bestIndex = -1;
        boolean tied = false;
        for (int i = 0; i < scores.length; i++) {
            if (scores[i] > best) {
                best = scores[i];
                bestIndex = i;
                tied = false;
            } else if (scores[i] == best) {
                tied = true;
            }
        }
        return tied ? -1 : bestIndex;
    }
    public static String describe(Display display) {
        Point size = SafeAreaManager.rawDisplaySize(display);
        return "屏幕 " + display.getDisplayId() + " · " + size.x + "×" + size.y + " · " + SafeAreaManager.rotation(display) * 90 + "° · " + display.getName();
    }
}
