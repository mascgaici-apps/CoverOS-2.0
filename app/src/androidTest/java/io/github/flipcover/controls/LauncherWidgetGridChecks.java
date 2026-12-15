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
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

/** Regression check for the materialized six-column Samsung cover-card page. */
final class LauncherWidgetGridChecks {
    private final Instrumentation test;
    private int assertions;
    LauncherWidgetGridChecks(Instrumentation test) { this.test = test; }
    private void require(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }
    private void main(Runnable action) { test.runOnMainSync(action); test.waitForIdleSync(); }

    String run() throws Exception {
        require(android.os.Build.VERSION.SDK_INT >= 31, "dynamic RemoteViews layouts require Android 12 or newer");
        Context context = test.getTargetContext();
        Prefs prefs = new Prefs(context);
        Activity activity = test.startActivitySync(new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        AppCatalogCache catalog = CoverApp.catalog(context);
        List<AppCatalogCache.Entry> entries = catalog.entriesBlocking();
        List<String> appIds = new ArrayList<>();
        for (AppCatalogCache.Entry entry : entries) {
            if (appIds.size() == AppWorkspaceLayout.MAX_APPS) break;
            appIds.add(entry.id());
        }
        require(!appIds.isEmpty(), "fixture has installed apps to render");
        test.getUiAutomation().adoptShellPermissionIdentity(
                "android.permission.BIND_APPWIDGET", "android.permission.ADD_TRUSTED_DISPLAY");
        SurfaceTexture texture = new SurfaceTexture(false);
        texture.setDefaultBufferSize(720, 748);
        android.view.Surface surface = new android.view.Surface(texture);
        VirtualDisplay display = context.getSystemService(DisplayManager.class).createVirtualDisplay(
                "CoverOS static launcher regression", 720, 748, 320, surface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY | (1 << 10));
        require(display != null, "secondary display created");
        AppWidgetHost host = new AppWidgetHost(context, 0x4c475249);
        LauncherWidgetBridge bridge = CoverApp.launcherWidgets(context);
        int widgetId = -1;
        try {
            int target = display.getDisplay().getDisplayId();
            prefs.data.edit().clear().putInt("display", target).putString("hub_sort", "manual").commit();
            prefs.saveWorkspace(AppWorkspaceLayout.sequential(appIds), false);
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            Bundle options = new Bundle();
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 310);
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 310);
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 280);
            options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 280);
            host.deleteHost();
            widgetId = host.allocateAppWidgetId();
            require(manager.bindAppWidgetIdIfAllowed(widgetId, new ComponentName(context, LauncherWidgetProvider.class), options),
                    "native launcher widget binds on emulator");
            final AppWidgetHostView[] card = {null};
            final android.widget.RemoteViews[] renderedCard = {null};
            final int boundId = widgetId;
            main(() -> {
                host.startListening();
                android.appwidget.AppWidgetProviderInfo provider = manager.getAppWidgetInfo(boundId);
                require(provider != null, "bound launcher widget resolves its provider metadata");
                card[0] = host.createView(activity, boundId, provider);
                card[0].setPadding(0, 0, 0, 0);
                FrameLayout root = new FrameLayout(activity);
                root.addView(card[0], new FrameLayout.LayoutParams(Ui.dp(activity, 310), Ui.dp(activity, 280)));
                activity.setContentView(root);
                activity.getWindow().getInsetsController().hide(android.view.WindowInsets.Type.systemBars());
                // Exercise the exact production RemoteViews renderer, then deliver its
                // result to the real AppWidgetHostView. Do not route this fixture through
                // CoverService's optional deferred-update policy: that policy is unrelated
                // to RemoteViews inflation and can intentionally postpone a card refresh.
                LauncherWidgetBridge.State renderState = new LauncherWidgetBridge.State();
                LauncherWidgetBridge.Recents noRecents = new LauncherWidgetBridge.Recents(
                        List.of(), false, false, false, false, "");
                android.widget.RemoteViews rendered = new LauncherWidgetViews(
                        context, prefs, display.getDisplay(), boundId, renderState, noRecents,
                        new HashSet<>(), new HashSet<>(), new HashMap<>()).render();
                require(rendered != null, "production renderer returns a RemoteViews card");
                renderedCard[0] = rendered;
            });
            // Let AppWidgetHost deliver its initial/provider update first. A late host
            // callback can otherwise replace the manually rendered card with the
            // provider preview layout, making the assertion race-dependent.
            manager.updateAppWidget(boundId, renderedCard[0]);
            test.waitForIdleSync();
            main(() -> card[0].updateAppWidget(renderedCard[0]));
            long deadline = android.os.SystemClock.uptimeMillis() + 10000;
            ViewGroup[] grid = {null};
            while (grid[0] == null && android.os.SystemClock.uptimeMillis() < deadline) {
                main(() -> grid[0] = card[0].findViewById(R.id.launcher_static_grid));
                if (grid[0] == null) android.os.SystemClock.sleep(80);
            }
            if (grid[0] == null) {
                View direct = renderedCard[0].apply(activity, null);
                View directGrid = direct.findViewById(R.id.launcher_static_grid);
                View hostCatalog = card[0].findViewById(R.id.launcher_catalog);
                View hostBody = card[0].findViewById(R.id.launcher_body);
                String childInfo = "hostChildren=" + card[0].getChildCount();
                for (int i = 0; i < card[0].getChildCount(); i++) {
                    View child = card[0].getChildAt(i);
                    childInfo += ";child" + i + "=" + child.getClass().getSimpleName() + "#" + child.getId();
                }
                require(false, "native card static grid missing; directApplyGrid=" + (directGrid != null)
                        + "; hostCatalog=" + (hostCatalog != null) + "; hostBody=" + (hostBody != null)
                        + "; " + childInfo + "; renderFailure=" + bridge.lastRenderFailure()
                        + "; selectedDisplay=" + (Displays.selected(context, prefs) == null ? "null" : Displays.selected(context, prefs).getDisplayId())
                        + "; widgetProvider=" + manager.getAppWidgetInfo(boundId));
            }
            main(() -> {
                ViewGroup rows = card[0].findViewById(R.id.launcher_static_grid);
                int expectedRows = Math.min(5, (appIds.size() + 5) / 6);
                require(rows.getChildCount() == expectedRows, "first page contains up to five materialized rows");
                int visibleCells = 0;
                for (int r = 0; r < rows.getChildCount(); r++) {
                    View child = rows.getChildAt(r);
                    require(child instanceof ViewGroup, "each static row is a ViewGroup");
                    ViewGroup row = (ViewGroup) child;
                    int expectedColumns = Math.min(6, appIds.size() - r * 6);
                    require(row.getChildCount() == expectedColumns, "row " + r + " contains the expected number of app tiles");
                    for (int c = 0; c < row.getChildCount(); c++) {
                        View tile = row.getChildAt(c);
                        require(tile.findViewById(R.id.launcher_cell) != null, "tile has a clickable app-cell root");
                        require(tile.findViewById(R.id.launcher_cell).isClickable(), "each app tile owns its independent click PendingIntent");
                        visibleCells++;
                    }
                }
                require(visibleCells == Math.min(30, appIds.size()), "first page exposes at most 30 tiles in six columns");
                require(card[0].findViewById(R.id.launcher_pins).getVisibility() == View.GONE,
                        "Samsung card hides the recent-app strip");
                if (appIds.size() > 30) {
                    require(card[0].findViewById(R.id.launcher_pager).getVisibility() == View.VISIBLE,
                            "multi-page catalog shows the page controls");
                    require(card[0].findViewById(R.id.launcher_pager).getHeight() > 0,
                            "page controls retain a non-zero measured height");
                    require(card[0].findViewById(R.id.launcher_next).isEnabled(),
                            "next-page control is enabled when more than 30 apps exist");
                } else {
                    require(card[0].findViewById(R.id.launcher_pager).getVisibility() == View.GONE,
                            "single-page catalog hides page controls");
                }
            });
            return "PASS: static six-column card, independent clickable app tiles, bounded 30-item pages and visible pager; " + assertions + " assertions";
        } finally {
            int cleanupId = widgetId;
            main(() -> {
                if (cleanupId >= 0) {
                    Bundle hidden = new Bundle(); hidden.putBoolean("visible", false);
                    bridge.optionsChanged(cleanupId, hidden);
                    bridge.remove(cleanupId);
                }
                host.stopListening();
                if (cleanupId >= 0) host.deleteAppWidgetId(cleanupId);
                host.deleteHost();
                activity.finish();
            });
            display.release(); surface.release(); texture.release();
            test.getUiAutomation().dropShellPermissionIdentity();
        }
    }
}
