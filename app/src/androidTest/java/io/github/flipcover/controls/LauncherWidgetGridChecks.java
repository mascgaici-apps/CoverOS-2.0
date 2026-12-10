package io.github.flipcover.controls;

import android.app.Activity;
import android.app.Instrumentation;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.SurfaceTexture;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridView;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Focused regression check for the Samsung cover-card's six-column continuous app grid. */
final class LauncherWidgetGridChecks {
    private final Instrumentation test;
    private int assertions;
    LauncherWidgetGridChecks(Instrumentation test) { this.test = test; }

    private void require(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }

    private void main(Runnable action) {
        test.runOnMainSync(action);
        test.waitForIdleSync();
    }

    private void until(BooleanSupplier condition, String message) {
        long deadline = SystemClock.uptimeMillis() + 10000;
        boolean ready = false;
        while (!ready && SystemClock.uptimeMillis() < deadline) {
            boolean[] result = {false};
            main(() -> result[0] = condition.getAsBoolean());
            ready = result[0];
            if (!ready) SystemClock.sleep(80);
        }
        require(ready, message);
    }

    private void swipe(float x, float fromY, float toY, long durationMs) {
        long start = SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(
                start, start, android.view.MotionEvent.ACTION_DOWN, x, fromY, 0);
        test.getUiAutomation().injectInputEvent(down, true);
        down.recycle();
        int steps = 8;
        for (int i = 1; i <= steps; i++) {
            long at = start + durationMs * i / steps;
            float y = fromY + (toY - fromY) * i / steps;
            android.view.MotionEvent move = android.view.MotionEvent.obtain(
                    start, at, android.view.MotionEvent.ACTION_MOVE, x, y, 0);
            test.getUiAutomation().injectInputEvent(move, true);
            move.recycle();
            SystemClock.sleep(Math.max(1, durationMs / steps));
        }
        long end = SystemClock.uptimeMillis();
        android.view.MotionEvent up = android.view.MotionEvent.obtain(
                start, end, android.view.MotionEvent.ACTION_UP, x, toY, 0);
        test.getUiAutomation().injectInputEvent(up, true);
        up.recycle();
    }

    private int scrollOffset(GridView grid) {
        if (grid.getChildCount() == 0) return 0;
        return (grid.getFirstVisiblePosition() / Math.max(1, grid.getNumColumns()))
                * grid.getChildAt(0).getHeight() - grid.getChildAt(0).getTop();
    }

    String run() throws Exception {
        require(android.os.Build.VERSION.SDK_INT >= 31, "RemoteCollectionItems requires Android 12 or newer");
        Context context = test.getTargetContext();
        Prefs prefs = new Prefs(context);
        // Start the target process before reading Application-owned caches; an instrumentation
        // target context alone does not guarantee CoverApp.onCreate() has run yet.
        final Activity activity = test.startActivitySync(
                new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        AppCatalogCache catalog = CoverApp.catalog(context);
        List<AppCatalogCache.Entry> entries = catalog.entriesBlocking();
        List<String> appIds = new ArrayList<>();
        for (AppCatalogCache.Entry entry : entries) {
            if (appIds.size() == AppWorkspaceLayout.MAX_APPS) break;
            appIds.add(entry.id());
        }
        require(!appIds.isEmpty(), "fixture has installed apps to render the launcher grid");

        test.getUiAutomation().adoptShellPermissionIdentity(
                "android.permission.BIND_APPWIDGET", "android.permission.ADD_TRUSTED_DISPLAY");
        SurfaceTexture texture = new SurfaceTexture(false);
        texture.setDefaultBufferSize(720, 748);
        Surface surface = new Surface(texture);
        VirtualDisplay display = context.getSystemService(DisplayManager.class).createVirtualDisplay(
                "CoverOS six-column launcher regression", 720, 748, 320, surface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY | (1 << 10));
        require(display != null, "secondary display created");

        final AppWidgetHost[] host = {new AppWidgetHost(context, 0x4c475249)};
        LauncherWidgetBridge bridge = CoverApp.launcherWidgets(context);
        int widgetId = -1;
        try {
            int target = display.getDisplay().getDisplayId();
            prefs.data.edit().clear().putInt("display", target).putString("hub_sort", "manual").commit();
            prefs.saveWorkspace(AppWorkspaceLayout.sequential(appIds), false);
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            AppWidgetHostView[] card = {null};
            Activity hostActivity = activity;
            host[0].deleteHost();
            Bundle options = new Bundle();
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 310);
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 310);
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 280);
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 280);
            widgetId = host[0].allocateAppWidgetId();
            require(manager.bindAppWidgetIdIfAllowed(widgetId,
                    new ComponentName(context, LauncherWidgetProvider.class), options),
                    "native launcher widget binds on emulator");
            int boundId = widgetId;
            main(() -> {
                card[0] = host[0].createView(hostActivity, boundId, manager.getAppWidgetInfo(boundId));
                card[0].setPadding(0, 0, 0, 0);
                FrameLayout root = new FrameLayout(hostActivity);
                root.addView(card[0], new FrameLayout.LayoutParams(Ui.dp(hostActivity, 310),
                        Ui.dp(hostActivity, 280)));
                hostActivity.setContentView(root);
                hostActivity.getWindow().getInsetsController().hide(android.view.WindowInsets.Type.systemBars());
                host[0].startListening();
                Bundle visible = new Bundle();
                visible.putBoolean("visible", true);
                bridge.optionsChanged(boundId, visible);
                bridge.refresh();
            });

            until(() -> {
                String failure = bridge.lastRenderFailure();
                if (!failure.isEmpty()) throw new AssertionError("native card render failed: " + failure);
                View candidate = card[0].findViewById(R.id.launcher_grid);
                return candidate instanceof GridView
                        && ((GridView) candidate).getAdapter() != null
                        && ((GridView) candidate).getAdapter().getCount() == appIds.size();
            }, "native card installs the complete RemoteCollectionItems adapter");

            main(() -> {
                GridView grid = card[0].findViewById(R.id.launcher_grid);
                require(grid.getNumColumns() == 6, "cover card uses exactly six columns");
                require(grid.getStretchMode() == GridView.STRETCH_COLUMN_WIDTH,
                        "six columns evenly consume the available card width");
                require(grid.getAdapter().getCount() == appIds.size(),
                        "all installed apps remain in one continuous collection");
                int visibleRows = Math.min(5, appIds.size() / 6);
                int expectedVisibleCells = Math.min(appIds.size(), 30);
                require(grid.getChildCount() >= expectedVisibleCells,
                        "all available fixture cells fit within the five-row viewport");
                for (int row = 0; row < visibleRows; row++) {
                    View lastCell = grid.getChildAt(row * 6 + 5);
                    require(lastCell != null && lastCell.getBottom() <= grid.getHeight(),
                            "visible row " + (row + 1) + " is fully inside the card viewport");
                }
                require(grid.getColumnWidth() > 0
                                && Math.abs(grid.getColumnWidth() * 6 - grid.getWidth()) <= Ui.dp(hostActivity, 3),
                        "six grid columns fill the viewport without horizontal overflow");
                require(!grid.canScrollHorizontally(-1) && !grid.canScrollHorizontally(1),
                        "app catalog does not drift horizontally");
                require(card[0].findViewById(R.id.launcher_pins).getVisibility() == View.GONE
                                && ((ViewGroup) card[0].findViewById(R.id.launcher_dock_row)).getChildCount() == 0,
                        "Samsung card hides both recent-app strip and Dock");
                require(card[0].findViewById(R.id.launcher_summary).getVisibility() == View.GONE
                                && card[0].findViewById(R.id.launcher_search_field).getVisibility() == View.GONE
                                && card[0].findViewById(R.id.launcher_sort).getVisibility() == View.GONE
                                && card[0].findViewById(R.id.launcher_rail_panel).getVisibility() == View.GONE,
                        "Samsung card contains only the app catalog, without floating-hub chrome");
                require(card[0].findViewById(R.id.launcher_pager).getVisibility() == View.GONE
                                && card[0].findViewById(R.id.launcher_previous).getVisibility() == View.GONE
                                && card[0].findViewById(R.id.launcher_next).getVisibility() == View.GONE,
                        "card has no page arrows or paging strip");
                if (appIds.size() > 30) grid.smoothScrollBy(Math.max(1, grid.getHeight() / 2), 280);
            });
            if (appIds.size() > 30) {
                final int[] beforeSwipe = {0};
                final int[] gridLocation = {0, 0};
                main(() -> {
                    GridView grid = card[0].findViewById(R.id.launcher_grid);
                    grid.setSelection(0);
                    beforeSwipe[0] = scrollOffset(grid);
                    grid.getLocationOnScreen(gridLocation);
                });
                SystemClock.sleep(250);
                float x = gridLocation[0] + Ui.dp(context, 155);
                float bottom = gridLocation[1] + Ui.dp(context, 245);
                swipe(x, bottom, bottom - Ui.dp(context, 88), 260);
                SystemClock.sleep(350);
                final int[] afterSwipe = {0};
                main(() -> {
                    GridView grid = card[0].findViewById(R.id.launcher_grid);
                    afterSwipe[0] = scrollOffset(grid);
                    require(grid.canScrollVertically(-1) && grid.canScrollVertically(1),
                            "scrolled catalog supports vertical movement in both directions");
                    require(!grid.canScrollHorizontally(-1) && !grid.canScrollHorizontally(1),
                            "vertical scrolling remains locked to the Y axis");
                });
                int moved = afterSwipe[0] - beforeSwipe[0];
                require(moved > Ui.dp(context, 20),
                        "finger swipe moves the app grid by a corresponding partial scroll distance");
                require(moved < Ui.dp(context, 210),
                        "a short swipe does not snap the catalog by a full screen/page");
                main(() -> ((GridView) card[0].findViewById(R.id.launcher_grid)).smoothScrollToPosition(0));
                until(() -> ((GridView) card[0].findViewById(R.id.launcher_grid)).getFirstVisiblePosition() == 0,
                        "the app catalog can scroll back toward its beginning");
            }
            return "PASS: Samsung six-column app grid, five-row viewport when fixture permits, finger-distance continuous vertical scrolling without page snapping, no Dock or recents; "
                    + assertions + " assertions";
        } finally {
            int cleanupId = widgetId;
            main(() -> {
                if (cleanupId >= 0) {
                    Bundle hidden = new Bundle();
                    hidden.putBoolean("visible", false);
                    bridge.optionsChanged(cleanupId, hidden);
                    bridge.remove(cleanupId);
                }
                host[0].stopListening();
                if (cleanupId >= 0) host[0].deleteAppWidgetId(cleanupId);
                host[0].deleteHost();
                if (activity != null) activity.finish();
            });
            display.release();
            surface.release();
            texture.release();
            test.getUiAutomation().dropShellPermissionIdentity();
        }
    }
}
