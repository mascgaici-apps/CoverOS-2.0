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
import java.util.Map;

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
        Intent fillInRoute = new Intent().setData(new android.net.Uri.Builder().scheme("flipcover")
                .authority("launcher-item").appendPath("73").appendPath("9").appendPath("launch")
                .appendPath("app:com.example/com.example.MainActivity").build());
        require(LauncherWidgetActivity.resolvedWidget(fillInRoute) == 73, "collection click can recover widget ID from its unique data URI");
        require(LauncherWidgetActivity.resolvedDisplay(fillInRoute) == 9, "collection click can recover target display from its unique data URI");
        require("launch".equals(LauncherWidgetActivity.resolvedOperation(fillInRoute)), "collection click can recover operation from its unique data URI");
        require("app:com.example/com.example.MainActivity".equals(LauncherWidgetActivity.resolvedItem(fillInRoute)),
                "collection click can recover app component even when Samsung drops fill-in extras");
        Intent malformedRoute = new Intent()
                .setData(android.net.Uri.parse("flipcover://launcher-item/73/9/launch/app%3Acom.example%2Fcom.example.MainActivity?unexpected=1"))
                .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, 81)
                .putExtra("display", 11)
                .putExtra("operation", "launch")
                .putExtra("item", "app:com.example/com.example.MainActivity");
        require(LauncherWidgetActivity.resolvedWidget(malformedRoute) == 81
                        && LauncherWidgetActivity.resolvedDisplay(malformedRoute) == 11,
                "a collection URI with unexpected query data is rejected in favor of the explicit legacy extras");
        require("launch".equals(LauncherWidgetActivity.resolvedOperation(malformedRoute))
                        && "app:com.example/com.example.MainActivity".equals(LauncherWidgetActivity.resolvedItem(malformedRoute)),
                "malformed collection URI data cannot override the validated legacy route fields");
        Intent malformedOnly = new Intent().setData(android.net.Uri.parse(
                "flipcover://launcher-item/73/9/launch/app%3Acom.example%2Fcom.example.MainActivity#unexpected"));
        require(LauncherWidgetActivity.resolvedWidget(malformedOnly) == -1
                        && LauncherWidgetActivity.resolvedDisplay(malformedOnly) == -1
                        && LauncherWidgetActivity.resolvedOperation(malformedOnly) == null
                        && LauncherWidgetActivity.resolvedItem(malformedOnly) == null,
                "a malformed collection URI without legacy extras cannot manufacture a launch route");
        for (String invalidUri : List.of(
                "flipcover://launcher-item/0/9/launch/app%3Acom.example%2Fcom.example.MainActivity",
                "flipcover://launcher-item/73/0/launch/app%3Acom.example%2Fcom.example.MainActivity",
                "flipcover://launcher-item/73/9/side/app%3Acom.example%2Fcom.example.MainActivity",
                "flipcover://launcher-item/73/9/launch",
                "https://launcher-item/73/9/launch/app%3Acom.example%2Fcom.example.MainActivity",
                "flipcover://wrong-authority/73/9/launch/app%3Acom.example%2Fcom.example.MainActivity")) {
            Intent invalid = new Intent().setData(android.net.Uri.parse(invalidUri))
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 81)
                    .putExtra("display", 11)
                    .putExtra("operation", "launch")
                    .putExtra("item", "app:com.example/com.example.MainActivity");
            require(LauncherWidgetActivity.resolvedWidget(invalid) == 81
                            && LauncherWidgetActivity.resolvedDisplay(invalid) == 11
                            && "launch".equals(LauncherWidgetActivity.resolvedOperation(invalid))
                            && "app:com.example/com.example.MainActivity".equals(LauncherWidgetActivity.resolvedItem(invalid)),
                    "invalid collection URI " + invalidUri + " falls back consistently to explicit route extras");
        }
        Prefs prefs = new Prefs(context);
        Activity activity = test.startActivitySync(new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        AppCatalogCache catalog = CoverApp.catalog(context);
        List<AppCatalogCache.Entry> catalogEntries = catalog.entriesBlocking();
        List<AppCatalogCache.Entry> entries = catalogEntries;
        // The CI emulator may have fewer than 31 installed apps. Prepare disposable
        // catalog-only entries so the real AppWidgetHost check always exercises
        // scrolling and clicking beyond the first five rows.
        boolean installLongListFixture = entries.size() <= 30;
        if (installLongListFixture) {
            List<AppCatalogCache.Entry> fixture = new ArrayList<>(entries);
            for (int i = 0; fixture.size() <= 30; i++) {
                String component = new ComponentName(context.getPackageName(),
                        context.getPackageName() + ".SyntheticNativeGridEntry" + i).flattenToString();
                String id = "app:" + component;
                String label = "原生滚动测试应用 " + (i + 1);
                fixture.add(new AppCatalogCache.Entry(id, label, context.getPackageName(),
                        label.toLowerCase(java.util.Locale.ROOT)));
            }
            entries = List.copyOf(fixture);
        }
        List<AppCatalogCache.Entry> defaultOrder = AppLauncherModel.select(
                catalogEntries, List.of(), prefs.workspaceAliases(), "", "manual",
                List.of(), new AppSearchIndex(), Map.of());
        require(defaultOrder == catalogEntries,
                "the default unfiltered launcher reuses the immutable catalog snapshot without copying it");
        require(!AppLauncherModel.requiresRecentTasks("manual")
                        && !AppLauncherModel.requiresRecentTasks("name")
                        && AppLauncherModel.requiresRecentTasks("recent"),
                "only system-recent ordering requests recent task data");
        require(!AppLauncherModel.requiresUsage("manual")
                        && !AppLauncherModel.requiresUsage("reverse")
                        && AppLauncherModel.requiresUsage("used_most")
                        && AppLauncherModel.requiresUsage("used_least")
                        && AppLauncherModel.requiresUsage("last_used"),
                "only usage-based ordering requests persisted usage statistics");
        boolean verifiedCachedIconResource = false;
        for (AppCatalogCache.Entry entry : entries) {
            if (entry.iconResource() == 0) continue;
            android.content.ComponentName component = ActionCatalog.component(entry.id());
            try {
                android.content.pm.ActivityInfo info = context.getPackageManager().getActivityInfo(component, 0);
                int expectedResource = info.getIconResource();
                if (expectedResource == 0 && info.applicationInfo != null) expectedResource = info.applicationInfo.icon;
                require(entry.iconResource() == expectedResource,
                        "catalog-cached icon resource matches the launchable ActivityInfo metadata");
                verifiedCachedIconResource = true;
                break;
            } catch (android.content.pm.PackageManager.NameNotFoundException error) {
                throw new AssertionError("catalog icon fixture disappeared during metadata verification", error);
            }
        }
        require(verifiedCachedIconResource, "installed launcher entries expose reusable package icon resource metadata");
        boolean verifiedLaunchComponent = false;
        // Validate only components discovered from the real package manager catalog.
        // Synthetic entries below exist solely to guarantee a >30-item scrolling
        // fixture on small CI emulators; they are intentionally not launchable.
        for (AppCatalogCache.Entry entry : catalogEntries) {
            android.content.ComponentName component = ActionCatalog.component(entry.id());
            require(component != null && AppLauncher.validLaunchComponent(context, component),
                    "every installed catalog entry still resolves to an enabled exported launcher activity");
            verifiedLaunchComponent = true;
        }
        require(verifiedLaunchComponent, "installed app catalog contains components accepted by the launch preflight");
        android.content.ComponentName removedComponent = new android.content.ComponentName(
                context.getPackageName(), context.getPackageName() + ".RemovedLauncherFixture");
        require(!AppLauncher.validLaunchComponent(context, removedComponent),
                "a removed or stale component is rejected before an app launch is dispatched");
        List<String> appIds = new ArrayList<>();
        for (AppCatalogCache.Entry entry : entries) {
            if (appIds.size() == AppWorkspaceLayout.MAX_APPS) break;
            appIds.add(entry.id());
        }
        require(!appIds.isEmpty(), "fixture has installed apps to render");
        AppWorkspaceLayout directGrid = AppWorkspaceLayout.sequential(appIds, 6, 5);
        AppWorkspaceLayout entryGrid = AppWorkspaceLayout.sequentialEntries(entries.subList(0, appIds.size()), 6, 5);
        require(entryGrid.ordered().equals(appIds),
                "catalog entries map directly to the same continuous app order without an intermediate ID list");
        require(directGrid.columns() == 6 && directGrid.rows() == 5,
                "sequential app catalogs are constructed directly with the six-by-five grid dimensions");
        require(directGrid.ordered().equals(appIds),
                "direct grid construction preserves the complete app order without a projection pass");
        for (int i = 0; i < appIds.size(); i++) {
            require(directGrid.slot(appIds.get(i)) == i,
                    "direct grid construction assigns each app its continuous scroll slot");
        }
        // Exercise the full supported catalog boundary without relying on the
        // emulator's installed-app count. Every app must retain a unique stable
        // collection ID and a continuous scroll position through the 1000th item.
        List<AppCatalogCache.Entry> maximumCatalog = new ArrayList<>();
        java.util.Set<Long> stableIds = new java.util.HashSet<>();
        for (int i = 0; i < AppWorkspaceLayout.MAX_APPS; i++) {
            String component = new ComponentName(context.getPackageName(),
                    context.getPackageName() + ".SyntheticMaximumGridEntry" + i).flattenToString();
            String id = "app:" + component;
            maximumCatalog.add(new AppCatalogCache.Entry(id, "边界测试 " + i,
                    context.getPackageName(), "boundary " + i));
            require(stableIds.add(AppLauncherModel.itemId(id)),
                    "maximum-size catalog keeps every collection row ID unique");
        }
        AppWorkspaceLayout maximumGrid = AppWorkspaceLayout.sequentialEntries(maximumCatalog, 6, 5);
        require(maximumGrid.size() == AppWorkspaceLayout.MAX_APPS
                        && maximumGrid.slot(maximumCatalog.get(AppWorkspaceLayout.MAX_APPS - 1).id())
                        == AppWorkspaceLayout.MAX_APPS - 1,
                "the full 1000-app catalog preserves the final item's continuous scroll position");
        maximumCatalog.add(new AppCatalogCache.Entry("app:" + new ComponentName(
                context.getPackageName(), context.getPackageName() + ".SyntheticOverflowGridEntry").flattenToString(),
                "超限测试", context.getPackageName(), "overflow"));
        boolean rejectedOverflow = false;
        try { AppWorkspaceLayout.sequentialEntries(maximumCatalog, 6, 5); }
        catch (IllegalArgumentException expected) { rejectedOverflow = true; }
        require(rejectedOverflow, "the launcher grid rejects catalogs beyond its explicit 1000-app safety limit");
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
            if (installLongListFixture) catalog.setTestEntries(entries);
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
            android.widget.GridView[] grid = {null};
            while (grid[0] == null && android.os.SystemClock.uptimeMillis() < deadline) {
                main(() -> grid[0] = card[0].findViewById(R.id.launcher_grid));
                if (grid[0] == null || grid[0].getAdapter() == null
                        || grid[0].getAdapter().getCount() != appIds.size()) android.os.SystemClock.sleep(80);
                else break;
            }
            require(grid[0] != null && grid[0].getAdapter() != null,
                    "native card installs its supported GridView collection");
            main(() -> {
                android.widget.GridView apps = grid[0];
                require(apps.getNumColumns() == 6, "cover card keeps exactly six columns");
                View cardSurface = card[0].findViewById(R.id.launcher_background);
                require(cardSurface != null && cardSurface.getBackground() != null
                                && cardSurface.getBackground().getAlpha() == 0,
                        "the full launcher card surface remains transparent and borderless");
                View firstCell = apps.getChildAt(0);
                require(firstCell != null && (firstCell.getBackground() == null
                                || firstCell.getBackground().getAlpha() == 0),
                        "individual app cells have no visible background fill or border");
                android.widget.ImageView firstIcon = firstCell == null
                        ? null : firstCell.findViewById(R.id.launcher_icon);
                require(firstIcon != null && firstIcon.getColorFilter() == null
                                && firstIcon.getImageTintList() == null,
                        "application icons retain their native colors without a card-level tint");
                // Check every tile currently inflated by GridView, not just the
                // first package icon: resource-backed and bitmap-fallback icons
                // must both keep their own artwork and original color treatment.
                for (int index = 0; index < apps.getChildCount(); index++) {
                    View tile = apps.getChildAt(index);
                    android.widget.ImageView icon = tile.findViewById(R.id.launcher_icon);
                    require(icon != null && icon.getColorFilter() == null
                                    && icon.getImageTintList() == null,
                            "every visible app icon remains untinted in the native card");
                }
                require(apps.getAdapter().getCount() == appIds.size(),
                        "all installed apps are present in one continuous scroll collection");
                require(apps.getChildCount() > 0, "first app rows are visible in the viewport");
                require(apps.getHeight() > 0, "grid has a measured vertical viewport");
                require(card[0].findViewById(R.id.launcher_pins).getVisibility() == View.GONE,
                        "Samsung card hides the recent-app strip");
                require(card[0].findViewById(R.id.launcher_pager).getVisibility() == View.GONE,
                        "continuous vertical scrolling does not show page arrows");
                require(apps.getChildCount() == Math.min(30, appIds.size()),
                        "the initial viewport presents exactly five rows of six apps when the catalog has at least 30");
                if (appIds.size() > 30) apps.setSelection(30);
            });
            if (appIds.size() > 30) {
                long scrollDeadline = android.os.SystemClock.uptimeMillis() + 3000;
                int lastVisible = -1;
                while (lastVisible < 30 && android.os.SystemClock.uptimeMillis() < scrollDeadline) {
                    final int[] position = {-1};
                    main(() -> position[0] = grid[0].getLastVisiblePosition());
                    lastVisible = position[0];
                    if (lastVisible < 30) android.os.SystemClock.sleep(40);
                }
                require(lastVisible >= 30,
                        "the 31st app becomes visible after scrolling beyond the first 30 apps");
            }
            // Capture the actual Activity Intent delivered by the widget host. Finishing
            // in onActivityCreated prevents the launch Activity from reaching onResume,
            // where it would otherwise dispatch the selected real app.
            java.util.concurrent.atomic.AtomicReference<Intent> capturedRoute =
                    new java.util.concurrent.atomic.AtomicReference<>();
            android.app.Application application = (android.app.Application) context.getApplicationContext();
            android.app.Application.ActivityLifecycleCallbacks routeCapture =
                    new android.app.Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityCreated(Activity launched, Bundle state) {
                    if (launched instanceof LauncherWidgetActivity) {
                        capturedRoute.compareAndSet(null, new Intent(launched.getIntent()));
                        launched.finish();
                    }
                }
                @Override public void onActivityStarted(Activity launched) { }
                @Override public void onActivityResumed(Activity launched) { }
                @Override public void onActivityPaused(Activity launched) { }
                @Override public void onActivityStopped(Activity launched) { }
                @Override public void onActivitySaveInstanceState(Activity launched, Bundle state) { }
                @Override public void onActivityDestroyed(Activity launched) { }
            };
            application.registerActivityLifecycleCallbacks(routeCapture);
            try {
                List<AppCatalogCache.Entry> expectedOrder = AppLauncherModel.select(
                        catalog.snapshot(), List.of(), prefs.workspaceAliases(), "",
                        prefs.hubSort(), List.of(), new AppSearchIndex(), prefs.hubUsage());
                int clickPosition = appIds.size() > 30 ? 30 : 0;
                String expectedItem = expectedOrder.get(clickPosition).id();
                String expectedLabel = AppLauncherModel.label(
                        expectedItem, prefs.workspaceAliases(), catalog);
                final int targetPosition = clickPosition;
                main(() -> grid[0].setSelection(targetPosition));
                long positionDeadline = android.os.SystemClock.uptimeMillis() + 3000;
                int lastVisible = -1;
                while (lastVisible < clickPosition && android.os.SystemClock.uptimeMillis() < positionDeadline) {
                    final int[] position = {-1};
                    main(() -> position[0] = grid[0].getLastVisiblePosition());
                    lastVisible = position[0];
                    if (lastVisible < clickPosition) android.os.SystemClock.sleep(40);
                }
                require(lastVisible >= clickPosition, "the selected app row is visible before its click is tested");
                main(() -> {
                    android.widget.GridView apps = grid[0];
                    int childIndex = targetPosition - apps.getFirstVisiblePosition();
                    View tile = childIndex >= 0 && childIndex < apps.getChildCount()
                            ? apps.getChildAt(childIndex) : null;
                    require(tile != null,
                            "the selected visible app has a materialized collection row");
                    CharSequence description = tile.getContentDescription();
                    require(description != null && description.toString().startsWith(expectedLabel),
                            "the selected tile represents the expected app, including apps after the first 30");
                    // AdapterView owns collection clicks. RemoteViews installs its
                    // PendingIntent-template listener on GridView, while the item
                    // root only carries the fill-in response tag.
                    require(apps.performItemClick(tile, targetPosition,
                                    apps.getAdapter().getItemId(targetPosition)),
                            "tapping the selected collection row dispatches its fill-in route");
                });
                long routeDeadline = android.os.SystemClock.uptimeMillis() + 8000;
                while (capturedRoute.get() == null
                        && android.os.SystemClock.uptimeMillis() < routeDeadline) {
                    android.os.SystemClock.sleep(50);
                }
                Intent actualRoute = capturedRoute.get();
                require(actualRoute != null,
                        "a real GridView tile tap launches the dedicated Activity without opening the selected app");
                require(expectedItem.equals(LauncherWidgetActivity.resolvedItem(actualRoute)),
                        "the actual delivered Intent preserves the tapped app identity");
                require(widgetId == LauncherWidgetActivity.resolvedWidget(actualRoute),
                        "the actual delivered Intent preserves the owning widget ID");
                require(target == LauncherWidgetActivity.resolvedDisplay(actualRoute),
                        "the actual delivered Intent preserves the target display ID");
                require("launch".equals(LauncherWidgetActivity.resolvedOperation(actualRoute)),
                        "the actual delivered Intent preserves the app-launch operation");
            } finally {
                application.unregisterActivityLifecycleCallbacks(routeCapture);
            }
            return "PASS: six-column vertically scrolling card, stable collection click routing and URI fallback; " + assertions + " assertions";
        } finally {
            if (installLongListFixture) catalog.setTestEntries(null);
            int cleanupId = widgetId;
            main(() -> {
                if (cleanupId >= 0) {
                    long[] beforeHide = bridge.launchOwnerToken(cleanupId);
                    require(beforeHide != null && bridge.launchOwnerActive(cleanupId, beforeHide[0], beforeHide[1]),
                            "native-card fallback token is valid while its owning card remains active");
                    Bundle hidden = new Bundle(); hidden.putBoolean("visible", false);
                    bridge.optionsChanged(cleanupId, hidden);
                    require(!bridge.launchOwnerActive(cleanupId, beforeHide[0], beforeHide[1]),
                            "hiding a native card invalidates its pending foreground-handoff launch token");
                    long[] ownerToken = bridge.launchOwnerToken(cleanupId);
                    require(ownerToken != null && bridge.launchOwnerActive(cleanupId, ownerToken[0], ownerToken[1]),
                            "a new token remains valid for the still-bound card after a visibility transition");
                    bridge.remove(cleanupId);
                    require(!bridge.launchOwnerActive(cleanupId, ownerToken[0], ownerToken[1]),
                            "removing a native card invalidates any pending foreground-handoff launch token");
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
