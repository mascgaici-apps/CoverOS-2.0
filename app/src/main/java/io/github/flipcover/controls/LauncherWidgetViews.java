package io.github.flipcover.controls;

import android.app.ActivityOptions;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.util.TypedValue;
import android.view.Display;
import android.view.View;
import android.widget.RemoteViews;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONObject;

/** RemoteViews adapter for the same workspace, folder tree, launcher rules and design tokens. */
final class LauncherWidgetViews {
    // The hub uses an empty query; matches() returns before touching the index cache.
    // Reuse this immutable-in-practice index instead of allocating one per card refresh.
    private static final AppSearchIndex EMPTY_QUERY_INDEX = new AppSearchIndex();
    private final Context context;
    private final Prefs prefs;
    private final AppCatalogCache cache;
    private final Display display;
    private final int widget;
    private final LauncherWidgetBridge.State state;
    private final LauncherWidgetBridge.Recents recents;
    private final Set<String> shownIcons;
    private final Set<String> requestedIcons;
    private final Map<String, Bitmap> bitmaps;
    private final JSONObject aliases;
    private final Map<String, Integer> badges;
    LauncherWidgetViews(Context context, Prefs prefs, Display display, int widget, LauncherWidgetBridge.State state, LauncherWidgetBridge.Recents recents, Set<String> shownIcons, Set<String> requestedIcons, Map<String, Bitmap> bitmaps) {
        this.context = AppLauncherStyle.fixedFontContext(context.createDisplayContext(display)); this.prefs = prefs; this.display = display; this.widget = widget; this.state = state; this.recents = recents; this.shownIcons = shownIcons; this.requestedIcons = requestedIcons;
        this.bitmaps = bitmaps;
        cache = CoverApp.catalog(context); aliases = prefs.workspaceAliases(); badges = AppLauncherModel.badges(prefs.workspaceBadges(), CoverNotifications.ready(), CoverNotifications.snapshot());
    }
    static RemoteViews message(Context context, String text) {
        RemoteViews view = base(context);
        view.setTextViewText(R.id.launcher_empty, text); view.setViewVisibility(R.id.launcher_pager, View.GONE); view.setViewVisibility(R.id.launcher_edit, View.GONE); return view;
    }
    private static RemoteViews base(Context context) {
        return base(context, false);
    }
    private static RemoteViews base(Context context, boolean hubLayout) {
        RemoteViews view = new RemoteViews(context.getPackageName(), hubLayout ? R.layout.launcher_widget_hub : R.layout.launcher_widget);
        view.setInt(R.id.launcher_background, "setBackgroundColor", hubLayout ? android.graphics.Color.TRANSPARENT : Ui.SURFACE);
        view.setViewPadding(hubLayout ? R.id.launcher_catalog : R.id.launcher_panel, Ui.dp(context, AppLauncherStyle.PANEL_PADDING_X), Ui.dp(context, AppLauncherStyle.PANEL_PADDING_Y), Ui.dp(context, AppLauncherStyle.PANEL_PADDING_X), Ui.dp(context, AppLauncherStyle.PANEL_PADDING_Y));
        view.setTextColor(R.id.launcher_title, hubLayout ? Ui.MUTED : Ui.TEXT); view.setTextColor(R.id.launcher_back, Ui.TEXT);
        view.setTextColor(R.id.launcher_empty, Ui.MUTED); if (!hubLayout) view.setTextColor(R.id.launcher_page, Ui.MUTED);
        if (hubLayout && Build.VERSION.SDK_INT >= 31) {
            view.setTextColor(R.id.launcher_search, Ui.MUTED); view.setTextColor(R.id.launcher_sort, Ui.TEXT); view.setTextColor(R.id.launcher_refresh, Ui.MUTED);
            view.setInt(R.id.launcher_catalog, "setBackgroundColor", android.graphics.Color.TRANSPARENT);
            view.setTextViewTextSize(R.id.launcher_search, TypedValue.COMPLEX_UNIT_DIP, AppLauncherStyle.HUB_SEARCH_TEXT);
            view.setTextViewTextSize(R.id.launcher_sort, TypedValue.COMPLEX_UNIT_DIP, AppLauncherStyle.HUB_SORT_TEXT);
            view.setTextViewTextSize(R.id.launcher_title, TypedValue.COMPLEX_UNIT_DIP, AppLauncherStyle.HUB_SUMMARY_TEXT);
            view.setTextViewTextSize(R.id.launcher_refresh, TypedValue.COMPLEX_UNIT_DIP, AppLauncherStyle.HUB_RECENT_TEXT);
            view.setViewLayoutWidth(R.id.launcher_sort, AppLauncherStyle.HUB_SORT_WIDTH, TypedValue.COMPLEX_UNIT_DIP);
            view.setViewLayoutWidth(R.id.launcher_back, -1, TypedValue.COMPLEX_UNIT_PX);
            int field = Ui.dp(context, AppLauncherStyle.HUB_FIELD_PADDING), button = Ui.dp(context, AppLauncherStyle.HUB_BUTTON_PADDING), sort = Ui.dp(context, AppLauncherStyle.HUB_SORT_PADDING);
            view.setViewPadding(R.id.launcher_search, Ui.dp(context, AppLauncherStyle.HUB_SEARCH_PADDING), field, field, field);
            view.setViewPadding(R.id.launcher_sort, sort, field, sort, field);
            view.setViewPadding(R.id.launcher_edit, button, button, button, button);
        }
        if (Build.VERSION.SDK_INT >= 31) {
            if (hubLayout) view.setInt(R.id.launcher_rail_surface, "setBackgroundColor", android.graphics.Color.TRANSPARENT);
            else view.setColorStateList(R.id.launcher_rail, "setBackgroundTintList", ColorStateList.valueOf(Ui.SURFACE));
            if (!hubLayout) view.setInt(R.id.launcher_refresh, "setColorFilter", Ui.TEXT);
            for (int id : new int[]{R.id.launcher_edit, R.id.launcher_previous, R.id.launcher_next}) view.setInt(id, "setColorFilter", Ui.TEXT);
        }
        return view;
    }
    RemoteViews render() {
        if (Build.VERSION.SDK_INT < 31) return message(context, "原生启动器卡片需要 Android 12 或更新版本");
        boolean hubLayout = true; // The Samsung cover card uses the same app-first catalog in every orientation.
        WidgetSafeArea.Frame frame = hubLayout ? CoverApp.widgets(context).launcherFrame(widget) : CoverApp.widgets(context).frame(widget);
        float density = context.getResources().getDisplayMetrics().density; boolean right = prefs.handSide().equals("right");
        int topSpace = 0;
        if (SafeAreaManager.rotation(display) == android.view.Surface.ROTATION_180) {
            WidgetSafeArea.Frame available = CoverApp.widgets(context).launcherFrame(widget, true);
            topSpace = Math.max(0, Ui.dp(context, frame.top()) - Ui.dp(context, available.top())); frame = available;
        }
        AppLauncherStyle.HubGeometry hubGeometry = AppLauncherStyle.hubGeometry(Ui.dp(context, frame.width()), Ui.dp(context, frame.height()), density, right, true, topSpace);
        List<String> pins = prefs.hubPins();
        float headerHeight = 0;
        // The Samsung card uses a native GridView collection with vertical
        // scrolling. The viewport belongs entirely to the app grid; no page strip is reserved.
        float pageHeight = 0;
        // The simplified cover card is intentionally edge-to-edge and borderless.
        // Keep the legacy inset only for the non-hub widget; the six-column hub uses
        // the full transparent card area so five complete rows fit its viewport.
        float surfaceInset = hubLayout ? 0f : AppLauncherStyle.SURFACE_INSET;
        float dockWidth = frame.width() - 2 * surfaceInset;
        float width = frame.width() - 2 * surfaceInset;
        float height = frame.height() - 2 * surfaceInset - pageHeight;
        // Keep the app catalog in the native GridView collection. Its rows are
        // supplied as RemoteCollectionItems, so Android can virtualize the visible
        // window while preserving the six-column vertical-scroll layout. Each row
        // receives its own fill-in route and shares the collection's Activity template.
        int columns = AppLauncherStyle.GRID_COLUMNS, rows = 5;
        if (width < 80 || height < 60) return message(context, "卡片空间不足，请调整尺寸");
        // Keep this card deliberately simple: a flat app list, with no workspace
        // folders or manual-position projection. This avoids folder tiles occupying
        // launch slots and makes every visible cell map directly to one app ID.
        state.closeFolder();
        AppWorkspaceLayout.Folder opened = null;
        float gridHeight = height;
        String hubSort = prefs.hubSort();
        // The default name/manual order needs neither task ranking nor usage statistics.
        // Avoid querying recent tasks and parsing the persisted usage map on ordinary refreshes.
        List<RecentTasks.Task> sortTasks = hubSort.equals("recent") ? recents.tasks() : List.of();
        Map<String, AppLauncherModel.Usage> sortUsage =
                hubSort.equals("used_most") || hubSort.equals("used_least") || hubSort.equals("last_used")
                        ? prefs.hubUsage() : Map.of();
        List<AppCatalogCache.Entry> selected = AppLauncherModel.select(
                cache.snapshot(), List.of(), aliases, "", hubSort, sortTasks, EMPTY_QUERY_INDEX, sortUsage);
        // Consume catalog entries directly; avoid a temporary ID list and stream
        // pipeline on every full RemoteViews collection rebuild.
        AppWorkspaceLayout layout = AppWorkspaceLayout.sequentialEntries(selected, columns, rows);
        int capacity = columns * rows;
        // Materialize the ordered collection once. The same sequence drives both
        // page accounting and RemoteCollectionItems, avoiding repeated key copies
        // and sorting during every full-card refresh.
        List<String> orderedApps = layout.ordered();
        state.pages = Math.max(1, (orderedApps.size() + capacity - 1) / capacity);
        state.page = Math.max(0, Math.min(state.page, state.pages - 1));
        RemoteViews view = base(context, hubLayout);
        // Samsung's cover host may retain the previous orientation's measured
        // MATCH_PARENT child bounds. Pin the content panel to the freshly sampled
        // safe frame in physical pixels so a quarter-turn cannot keep the old
        // width/height and clip the grid to a fraction of the new card.
        view.setViewLayoutWidth(R.id.launcher_panel, Ui.dp(context, frame.width()), TypedValue.COMPLEX_UNIT_PX);
        view.setViewLayoutHeight(R.id.launcher_panel, Ui.dp(context, frame.height()), TypedValue.COMPLEX_UNIT_PX);
        view.setViewLayoutMargin(R.id.launcher_panel, RemoteViews.MARGIN_LEFT, Ui.dp(context, frame.left()), TypedValue.COMPLEX_UNIT_PX);
        view.setViewLayoutMargin(R.id.launcher_panel, RemoteViews.MARGIN_TOP, Ui.dp(context, frame.top()), TypedValue.COMPLEX_UNIT_PX);
        view.setViewLayoutMargin(R.id.launcher_panel, RemoteViews.MARGIN_RIGHT, 0, TypedValue.COMPLEX_UNIT_PX);
        view.setViewLayoutMargin(R.id.launcher_panel, RemoteViews.MARGIN_BOTTOM, 0, TypedValue.COMPLEX_UNIT_PX);
        view.setViewPadding(R.id.launcher_panel, 0, 0, 0, 0);
        view.setViewPadding(R.id.launcher_catalog, 0, 0, 0, 0);
        view.setViewLayoutHeight(R.id.launcher_header, headerHeight, TypedValue.COMPLEX_UNIT_DIP);
        view.setViewVisibility(R.id.launcher_header, opened == null ? View.GONE : View.VISIBLE);
        view.setViewLayoutHeight(R.id.launcher_pager, 0, TypedValue.COMPLEX_UNIT_DIP);
        view.setViewVisibility(R.id.launcher_pager, View.GONE);
        view.setViewVisibility(R.id.launcher_pins, View.GONE);
        view.setViewVisibility(R.id.launcher_summary, View.GONE);
        view.setViewVisibility(R.id.launcher_search_field, View.GONE);
        view.setViewVisibility(R.id.launcher_sort, View.GONE);
        view.setViewVisibility(R.id.launcher_rail_panel, View.GONE);
        view.setViewVisibility(R.id.launcher_rail_tools, View.GONE);
        view.setViewVisibility(R.id.launcher_back, opened == null ? View.GONE : View.VISIBLE);
        geometry(view, R.id.launcher_catalog, 0, 0, frame.width(), frame.height());
        // Keep the card's left and right safety margins symmetric. Previously the
        // width reserved two insets but the origin stayed at zero, making the right
        // gutter twice as wide as the left on the cover-screen card.
        float contentLeft = surfaceInset;
        geometry(view, R.id.launcher_scroll, contentLeft, 0, width, gridHeight);
        geometry(view, R.id.launcher_empty, contentLeft, 0, width, height);
        if (hubLayout) {
            android.graphics.Rect search = AppLauncherStyle.searchBounds(hubGeometry.gridWidth(), density);
            geometry(view, R.id.launcher_search_field, search.left / density, 0, search.width() / density, search.height() / density);
            view.setViewLayoutHeight(R.id.launcher_rail_tools, 0, TypedValue.COMPLEX_UNIT_DIP);
            view.setViewLayoutMargin(R.id.launcher_rail_tools, RemoteViews.MARGIN_TOP, AppLauncherStyle.RAIL_GAP, TypedValue.COMPLEX_UNIT_DIP);
            view.setViewLayoutWidth(R.id.launcher_edit, 0, TypedValue.COMPLEX_UNIT_DIP);
            view.setViewLayoutHeight(R.id.launcher_edit, 0, TypedValue.COMPLEX_UNIT_DIP);
            int railPadding = 0;
            view.setViewPadding(R.id.launcher_rail_surface, railPadding, railPadding, railPadding, railPadding);
            view.setOnClickPendingIntent(R.id.launcher_search, action("surface", "search")); view.setOnClickPendingIntent(R.id.launcher_sort, action("surface", "sort"));
            view.setTextViewText(R.id.launcher_sort, AppLauncherModel.sortLabel(prefs.hubSort()));
            view.setTextViewText(R.id.launcher_refresh, recents.busy() ? "正在刷新…" : !recents.error().isEmpty() ? "刷新失败 · 重试" : !recents.known() ? "最近应用 · 刷新" : AppLauncherModel.recentStatus(pins.size(), RecentTasks.apps(recents.tasks(), AppDockLayout.packages(pins)).size()));
            view.setViewVisibility(R.id.launcher_body, View.VISIBLE);
        } else geometry(view, R.id.launcher_rail, (right ? width + AppLauncherStyle.RAIL_GAP : 0) + AppLauncherStyle.railOffset(density, right) / density, 0, AppLauncherStyle.RAIL_WIDTH, height);
        view.setTextViewText(R.id.launcher_title, opened == null ? "应用中心" : opened.name() + " · " + opened.members().size() + "/9");
        if (hubLayout && opened == null) view.setTextViewText(R.id.launcher_title, AppLauncherModel.catalogStatus(selected.size(), cache.ready(), cache.failed()));
        view.setViewVisibility(R.id.launcher_back, opened == null ? View.GONE : View.VISIBLE);
        if (!hubLayout) {
            view.setViewVisibility(R.id.launcher_title, opened == null ? View.VISIBLE : View.GONE);
            view.setViewVisibility(R.id.launcher_edit, opened == null ? View.VISIBLE : View.GONE);
            view.setViewVisibility(R.id.launcher_refresh, opened == null ? View.VISIBLE : View.GONE);
        }
        view.setViewLayoutWidth(R.id.launcher_back, -1, TypedValue.COMPLEX_UNIT_PX);
        view.setTextViewTextSize(R.id.launcher_back, TypedValue.COMPLEX_UNIT_DIP, AppLauncherStyle.FOLDER_RETURN_TEXT);
        view.setBoolean(R.id.launcher_back, "setSingleLine", true);
        view.setInt(R.id.launcher_back, "setGravity", android.view.Gravity.CENTER);
        int returnPadding = Ui.dp(context, AppLauncherStyle.HUB_SEARCH_PADDING); view.setViewPadding(R.id.launcher_back, returnPadding, 0, returnPadding, 0);
        view.setTextViewText(R.id.launcher_back, opened == null ? "" : "‹ 全部应用 · " + opened.name());
        view.setContentDescription(R.id.launcher_back, opened == null ? "返回应用列表" : "返回全部应用，当前文件夹：" + opened.name());
        view.setViewVisibility(R.id.launcher_empty, layout.size() == 0 ? View.VISIBLE : View.GONE);
        view.setTextViewText(R.id.launcher_empty, cache.ready() ? "未找到应用" : cache.failed() ? "应用目录暂不可用" : "正在读取应用…");
        view.setContentDescription(R.id.launcher_grid_scroller,
                opened == null ? "应用列表，六列，可上下滑动查看更多应用" : "文件夹成员列表，可上下滑动");
        String status = recents.busy() ? "正在刷新最近应用" : !recents.error().isEmpty() ? "最近应用不可用，点击重试" : !recents.known() ? "最近应用待刷新，点击刷新" : "刷新最近应用";
        view.setContentDescription(R.id.launcher_refresh, status);
        view.setTextViewText(R.id.launcher_refresh_status, recents.busy() ? "…" : !recents.error().isEmpty() ? "!" : "·");
        view.setViewVisibility(R.id.launcher_refresh_status, opened != null && !hubLayout ? View.GONE : recents.busy() || !recents.known() || !recents.error().isEmpty() ? View.VISIBLE : View.GONE);
        view.setBoolean(R.id.launcher_previous, "setEnabled", false); view.setBoolean(R.id.launcher_next, "setEnabled", false);
        view.setFloat(R.id.launcher_previous, "setAlpha", .5f); view.setFloat(R.id.launcher_next, "setAlpha", .5f);
        view.setOnClickPendingIntent(R.id.launcher_edit, action("edit", "")); view.setOnClickPendingIntent(R.id.launcher_back, action("back", ""));
        view.setOnClickPendingIntent(R.id.launcher_refresh, action("refresh", "")); view.setBoolean(R.id.launcher_refresh, "setEnabled", !recents.busy());
        view.setContentDescription(R.id.launcher_grid, opened == null
                ? "应用列表，六列，向上或向下滑动查看更多" : "文件夹，六列，向上或向下滑动查看更多");
        view.setViewVisibility(R.id.launcher_empty, layout.size() == 0 ? View.VISIBLE : View.GONE);
        float cellHeight = Math.max(1f, gridHeight / rows);
        float cellWidth = width / columns;
        view.setInt(R.id.launcher_grid, "setNumColumns", columns);
        view.setInt(R.id.launcher_grid, "setStretchMode", android.widget.GridView.STRETCH_COLUMN_WIDTH);
        view.setInt(R.id.launcher_grid, "setVerticalSpacing", 0);
        view.setInt(R.id.launcher_grid, "setHorizontalSpacing", 0);
        view.setViewPadding(R.id.launcher_grid, 0, 0, 0, 0);
        view.setViewLayoutWidth(R.id.launcher_grid, width, TypedValue.COMPLEX_UNIT_DIP);
        view.setViewLayoutHeight(R.id.launcher_grid, gridHeight, TypedValue.COMPLEX_UNIT_DIP);
        RemoteViews.RemoteCollectionItems.Builder gridItems =
                new RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(2);
        for (String id : orderedApps) {
            AppWorkspaceLayout.Folder folder = layout.folder(id);
            RemoteViews item = cell(id, folder, cellWidth, cellHeight, false, true);
            item.setViewLayoutWidth(R.id.launcher_cell, cellWidth, TypedValue.COMPLEX_UNIT_DIP);
            item.setViewLayoutHeight(R.id.launcher_cell, cellHeight, TypedValue.COMPLEX_UNIT_DIP);
            // Put the row identity in the fill-in Intent's data URI as well as
            // its legacy extras. The URI is the preferred route when present; these
            // fields still travel together as one collection fill-in Intent.
            item.setOnClickFillInIntent(R.id.launcher_cell, itemIntent(widget, display.getDisplayId(), id, folder != null));
            gridItems.addItem(AppLauncherModel.itemId(id), item);
        }
        view.setPendingIntentTemplate(R.id.launcher_grid, activityTemplate(templateIntent()));
        view.setRemoteAdapter(R.id.launcher_grid, gridItems.build());
        view.setViewVisibility(R.id.launcher_grid, View.VISIBLE);
        view.setViewVisibility(R.id.launcher_pager, View.GONE);
        view.setViewVisibility(R.id.launcher_previous, View.GONE);
        view.setViewVisibility(R.id.launcher_page, View.GONE);
        view.setViewVisibility(R.id.launcher_next, View.GONE);
        if (!hubLayout) view.setTextViewText(R.id.launcher_page, (state.page + 1) + " / " + state.pages);
        if (!hubLayout) { renderRail(view); renderDock(view, dockWidth, pins); }
        return view;
    }
    private float dimension(int resource) { return context.getResources().getDimension(resource) / context.getResources().getDisplayMetrics().density; }
    @androidx.annotation.RequiresApi(31)
    private void renderRail(RemoteViews view) {
        view.setViewVisibility(R.id.launcher_rail, View.VISIBLE);
        int padding = Ui.dp(context, AppLauncherStyle.RAIL_FRAME_PADDING); boolean hubLayout = SafeAreaManager.rotation(display) != android.view.Surface.ROTATION_0;
        view.setViewPadding(R.id.launcher_rail, hubLayout ? 0 : padding, hubLayout ? 0 : padding, hubLayout ? 0 : padding, hubLayout ? 0 : padding);
        List<String> favorites = prefs.actions("favorites");
        float height = AppLauncherStyle.RAIL_CELL;
        RemoteViews.RemoteCollectionItems.Builder items = new RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1);
        for (String id : favorites) {
            int rowWidth = AppLauncherStyle.RAIL_WIDTH - 2 * AppLauncherStyle.RAIL_FRAME_PADDING;
            RemoteViews row = cell(id, null, rowWidth, height, false, true);
            row.setViewLayoutWidth(R.id.launcher_cell, rowWidth, TypedValue.COMPLEX_UNIT_DIP); row.setViewLayoutHeight(R.id.launcher_cell, height, TypedValue.COMPLEX_UNIT_DIP);
            row.setViewPadding(R.id.launcher_cell, Ui.dp(context, AppLauncherStyle.RAIL_PADDING), Ui.dp(context, AppLauncherStyle.RAIL_PADDING), Ui.dp(context, AppLauncherStyle.RAIL_PADDING), Ui.dp(context, AppLauncherStyle.RAIL_PADDING)); row.setViewPadding(R.id.launcher_label, 0, Ui.dp(context, AppLauncherStyle.RAIL_LABEL_GAP), 0, 0);
            row.setViewVisibility(R.id.launcher_label, View.VISIBLE); row.setTextViewTextSize(R.id.launcher_label, TypedValue.COMPLEX_UNIT_DIP, AppLauncherStyle.RAIL_LABEL_SP);
            row.setViewLayoutWidth(R.id.launcher_icon, AppLauncherStyle.RAIL_ICON, TypedValue.COMPLEX_UNIT_DIP); row.setViewLayoutHeight(R.id.launcher_icon, AppLauncherStyle.RAIL_ICON, TypedValue.COMPLEX_UNIT_DIP);
            row.setContentDescription(R.id.launcher_cell, "侧栏：" + AppLauncherModel.label(id, aliases, cache));
            row.setBoolean(R.id.launcher_cell, "setFocusable", false);
            row.setOnClickFillInIntent(R.id.launcher_cell, new Intent().putExtra("item", id));
            items.addItem(AppLauncherModel.itemId(id), row);
        }
        // System-owned Activity PendingIntents preserve the tap's BAL authorization on Android 14+.
        Intent click = intent("side", null);
        PendingIntent template = activityTemplate(click);
        view.setPendingIntentTemplate(R.id.launcher_rail, template);
        view.setRemoteAdapter(R.id.launcher_rail, items.build());
    }
    @androidx.annotation.RequiresApi(31)
    private void renderDock(RemoteViews view, float width, List<String> pins) {
        float density = context.getResources().getDisplayMetrics().density;
        List<RecentTasks.Task> apps = RecentTasks.apps(recents.tasks(), AppDockLayout.packages(pins));
        AppDockLayout.Geometry geometry = AppDockLayout.fit(Ui.dp(context, width), pins.size(), apps.size(), density);
        List<RecentTasks.Task> shown = apps.subList(0, geometry.recentCount()); float size = geometry.cell() / density;
        float total = (geometry.chrome() + (pins.size() + shown.size()) * geometry.cell()) / density, x = AppLauncherStyle.DOCK_EDGE;
        geometry(view, R.id.launcher_dock_row, (width - total) / 2, AppLauncherStyle.DOCK_TOP, total, AppLauncherStyle.DOCK_ROW);
        view.setColorStateList(R.id.launcher_dock_row, "setBackgroundTintList", ColorStateList.valueOf(AppLauncherStyle.DOCK_COLOR));
        RemoteViews toggle = new RemoteViews(context.getPackageName(), R.layout.launcher_widget_disabled_apps);
        toggle.setContentDescription(R.id.launcher_cell, "全部应用（固定显示），九宫格按钮已禁用"); toggle.setOnClickPendingIntent(R.id.launcher_cell, null);
        toggle.setBoolean(R.id.launcher_cell, "setEnabled", false); toggle.setBoolean(R.id.launcher_cell, "setFocusable", false);
        for (int id : new int[]{R.id.launcher_icon, R.id.launcher_disabled_mark}) { toggle.setViewLayoutWidth(id, AppLauncherStyle.DOCK_APPS_ICON, TypedValue.COMPLEX_UNIT_DIP); toggle.setViewLayoutHeight(id, AppLauncherStyle.DOCK_APPS_ICON, TypedValue.COMPLEX_UNIT_DIP); toggle.setInt(id, "setColorFilter", Ui.TEXT); }
        toggle.setViewLayoutWidth(R.id.launcher_disabled_mark, AppLauncherStyle.DOCK_APPS_ICON * AppLauncherStyle.DOCK_DISABLED_SCALE, TypedValue.COMPLEX_UNIT_DIP);
        toggle.setViewLayoutHeight(R.id.launcher_disabled_mark, AppLauncherStyle.DOCK_APPS_ICON * AppLauncherStyle.DOCK_DISABLED_SCALE, TypedValue.COMPLEX_UNIT_DIP);
        toggle.setFloat(R.id.launcher_disabled_mark, "setAlpha", AppLauncherStyle.DOCK_DISABLED_ALPHA);
        place(view, R.id.launcher_dock_row, toggle, x, 0, AppLauncherStyle.DOCK_TOOL_WIDTH, AppLauncherStyle.DOCK_ROW); x += AppLauncherStyle.DOCK_TOOL_WIDTH;
        for (String id : pins) { RemoteViews pin = cell(id, null, size, AppLauncherStyle.DOCK_ROW, true, false); pin.setContentDescription(R.id.launcher_cell, "常用：" + AppLauncherModel.label(id, aliases, cache)); place(view, R.id.launcher_dock_row, pin, x, 0, size, AppLauncherStyle.DOCK_ROW); x += size; }
        if (!pins.isEmpty() && !shown.isEmpty()) {
            x += geometry.margin() / density; RemoteViews separator = new RemoteViews(context.getPackageName(), R.layout.launcher_widget_cell);
            separator.setViewVisibility(R.id.launcher_icon, View.GONE); separator.setViewVisibility(R.id.launcher_label, View.GONE); separator.setInt(R.id.launcher_cell, "setBackgroundColor", AppLauncherStyle.DOCK_SEPARATOR); separator.setBoolean(R.id.launcher_cell, "setFocusable", false);
            place(view, R.id.launcher_dock_row, separator, x, (AppLauncherStyle.DOCK_ROW - AppLauncherStyle.DOCK_SEPARATOR_HEIGHT) / 2f, geometry.separator() / density, AppLauncherStyle.DOCK_SEPARATOR_HEIGHT); x += (geometry.separator() + geometry.margin()) / density;
        }
        for (RecentTasks.Task task : shown) {
            String id = cache.launcher(task.packageName()); if (id == null) id = "app:" + task.component();
            RemoteViews recent = cell(id, null, size, AppLauncherStyle.DOCK_ROW, true, false); recent.setContentDescription(R.id.launcher_cell, "最近任务：" + AppLauncherModel.label(id, aliases, cache));
            try { recent.setOnClickPendingIntent(R.id.launcher_cell, activity("task", SystemRecentTasks.json(task).toString())); } catch (Exception error) { recent.setOnClickPendingIntent(R.id.launcher_cell, null); }
            recent.setBoolean(R.id.launcher_cell, "setEnabled", recents.known() && recents.canOpen() && !recents.busy()); recent.setFloat(R.id.launcher_cell, "setAlpha", recents.known() && recents.canOpen() ? 1 : .4f);
            place(view, R.id.launcher_dock_row, recent, x, 0, size, AppLauncherStyle.DOCK_ROW); x += size;
        }
        if (!shown.isEmpty()) {
            List<RecentTasks.Task> targets = AppDockLayout.clearTargets(recents.tasks(), pins, shown, CoverApp.taskLocks(context));
            String encoded = "[]"; try { encoded = AppRecentTasks.encode(targets); } catch (Exception ignored) { }
            RemoteViews clear = tool(R.drawable.ic_hub_clean, "清理可见最近应用的外屏后台任务，保留可见、固定和锁定任务", action("clear", encoded));
            clear.setViewLayoutWidth(R.id.launcher_icon, AppLauncherStyle.DOCK_CLEAR_ICON, TypedValue.COMPLEX_UNIT_DIP); clear.setViewLayoutHeight(R.id.launcher_icon, AppLauncherStyle.DOCK_CLEAR_ICON, TypedValue.COMPLEX_UNIT_DIP);
            clear.setBoolean(R.id.launcher_cell, "setEnabled", recents.known() && recents.canClear() && !recents.busy() && !targets.isEmpty()); place(view, R.id.launcher_dock_row, clear, x, 0, AppLauncherStyle.DOCK_TOOL_WIDTH, AppLauncherStyle.DOCK_ROW);
        }
        view.setViewVisibility(R.id.launcher_pins, View.VISIBLE);
    }
    private RemoteViews tool(int icon, String description, PendingIntent click) {
        RemoteViews view = new RemoteViews(context.getPackageName(), R.layout.launcher_widget_cell); view.setImageViewResource(R.id.launcher_icon, icon); view.setInt(R.id.launcher_icon, "setColorFilter", Ui.TEXT);
        view.setViewPadding(R.id.launcher_cell, 0, 0, 0, 0);
        view.setViewVisibility(R.id.launcher_label, View.GONE); view.setContentDescription(R.id.launcher_cell, description); view.setOnClickPendingIntent(R.id.launcher_cell, click); return view;
    }
    @androidx.annotation.RequiresApi(31)
    private void place(RemoteViews parent, int area, RemoteViews cell, float x, float y, float width, float height) { geometry(cell, R.id.launcher_cell, x, y, width, height); parent.addView(area, cell); }
    @androidx.annotation.RequiresApi(31)
    private RemoteViews cell(String id, AppWorkspaceLayout.Folder folder, float width, float height, boolean pin, boolean collection) {
        RemoteViews view = new RemoteViews(context.getPackageName(), folder == null ? R.layout.launcher_widget_cell : R.layout.launcher_widget_folder);
        int count = AppLauncherModel.badge(id, badges);
        String name = folder == null ? AppLauncherModel.label(id, aliases, cache) : folder.name();
        if (folder != null) { Set<String> packages = new HashSet<>(); count = 0; for (String member : folder.members()) { android.content.ComponentName component = ActionCatalog.component(member); if (component != null && packages.add(component.getPackageName())) count += badges.getOrDefault(component.getPackageName(), 0); } }
        view.setTextViewText(R.id.launcher_label, name + (count > 0 ? " · " + count : "")); view.setTextColor(R.id.launcher_label, Ui.TEXT);
        view.setTextViewTextSize(R.id.launcher_label, TypedValue.COMPLEX_UNIT_DIP, Math.min(8, AppLauncherStyle.LABEL_SP));
        view.setContentDescription(R.id.launcher_cell, name + (folder == null ? "" : "，文件夹，" + folder.members().size() + "个应用") + (count > 0 ? "，" + count + "条活动通知" : ""));
        view.setViewVisibility(R.id.launcher_label, !pin && (prefs.workspaceLabels() || folder != null) ? View.VISIBLE : View.GONE);
        int iconSize = pin ? AppLauncherStyle.dockIconSize(width) : Math.min(AppLauncherStyle.iconSize(prefs.workspaceDensity(), width), Math.max(18, (int) height - 18));
        if (!pin && !collection && state.folder != null) iconSize = AppLauncherStyle.folderMemberIconSize(width);
        boolean packageIcon = folder == null && setPackageIcon(view, id);
        Bitmap icon = null;
        if (folder != null) {
            android.widget.TextView label = Ui.text(context, name, AppLauncherStyle.LABEL_SP, Ui.TEXT); label.setSingleLine(); label.measure(0, 0);
            AppLauncherStyle.FolderGeometry layout = AppLauncherStyle.folderGeometry(context, Ui.dp(context, width), Ui.dp(context, height), label.getMeasuredHeight());
            float density = context.getResources().getDisplayMetrics().density; android.graphics.Rect surface = layout.surface(), preview = layout.preview(), text = layout.label();
            geometry(view, R.id.launcher_folder_surface, surface.left / density, surface.top / density, surface.width() / density, surface.height() / density);
            geometry(view, R.id.launcher_icon, (preview.left - surface.left) / density, (preview.top - surface.top) / density, preview.width() / density, preview.height() / density);
            geometry(view, R.id.launcher_label, (text.left - surface.left) / density, (text.top - surface.top) / density, text.width() / density, text.height() / density); icon = folderIcon(folder, preview.width());
            view.setColorStateList(R.id.launcher_folder_surface, "setBackgroundTintList", ColorStateList.valueOf(AppLauncherStyle.FOLDER_COLORS[folder.color()]));
        } else if (!packageIcon) icon = icon(id);
        if (folder == null) {
            view.setViewPadding(R.id.launcher_cell, Ui.dp(context, AppLauncherStyle.APP_PADDING), Ui.dp(context, AppLauncherStyle.APP_PADDING), Ui.dp(context, AppLauncherStyle.APP_PADDING), Ui.dp(context, AppLauncherStyle.APP_PADDING));
            view.setViewPadding(R.id.launcher_label, 0, Ui.dp(context, AppLauncherStyle.APP_LABEL_GAP), 0, 0);
            view.setViewLayoutWidth(R.id.launcher_icon, iconSize, TypedValue.COMPLEX_UNIT_DIP); view.setViewLayoutHeight(R.id.launcher_icon, iconSize, TypedValue.COMPLEX_UNIT_DIP);
        }
        // Package resource icons serialize as a small resource reference instead of a
        // per-item 48x48 bitmap. A full app catalog can otherwise exceed Binder's
        // RemoteViews transaction budget before Samsung's widget host can inflate it.
        if (!packageIcon) {
            if (icon == null) view.setImageViewResource(R.id.launcher_icon, R.drawable.ic_ms_apps);
            else view.setImageViewBitmap(R.id.launcher_icon, icon);
        }
        if (!collection) view.setOnClickPendingIntent(R.id.launcher_cell, folder == null ? activity("launch", id) : action("folder", id)); return view;
    }
    private boolean setPackageIcon(RemoteViews view, String id) {
        // The app catalog already queried ActivityInfo while scanning launchable
        // activities. Reuse its icon resource instead of issuing another
        // PackageManager lookup for every cell on every full collection refresh.
        AppCatalogCache.Entry entry = cache.entry(id);
        if (entry != null) {
            int resource = entry.iconResource();
            if (resource == 0) return false;
            try {
                view.setImageViewIcon(R.id.launcher_icon,
                        android.graphics.drawable.Icon.createWithResource(entry.packageName(), resource));
                return true;
            } catch (RuntimeException error) {
                return false;
            }
        }
        // Keep the fallback for non-catalog items such as stale pinned shortcuts.
        android.content.ComponentName component = ActionCatalog.component(id);
        if (component == null) return false;
        try {
            android.content.pm.ActivityInfo activity = context.getPackageManager().getActivityInfo(component, 0);
            int resource = activity.getIconResource();
            if (resource == 0 && activity.applicationInfo != null) resource = activity.applicationInfo.icon;
            if (resource == 0) return false;
            view.setImageViewIcon(R.id.launcher_icon, android.graphics.drawable.Icon.createWithResource(component.getPackageName(), resource));
            return true;
        } catch (android.content.pm.PackageManager.NameNotFoundException | RuntimeException error) {
            return false;
        }
    }
    private Bitmap icon(String id) {
        if (!id.startsWith("app:") && !id.startsWith("tile:")) {
            Drawable drawable = ActionCatalog.loadIcon(context, id); Bitmap result = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888); result.setDensity(Bitmap.DENSITY_NONE); drawable.setBounds(0, 0, 48, 48); drawable.draw(new Canvas(result)); return result;
        }
        shownIcons.add(id); if (bitmaps.containsKey(id)) { requestedIcons.add(id); return bitmaps.get(id); }
        Drawable drawable = cache.cachedIcon(context, id);
        // Completion updates must not restart decodes for icons evicted by another card.
        if (!(drawable instanceof BitmapDrawable bitmap)) { if (!requestedIcons.contains(id) && cache.requestIcon(id)) requestedIcons.add(id); return null; }
        requestedIcons.add(id); Bitmap result = bitmap.getBitmap();
        if (bitmaps.size() < AppWorkspaceLayout.MAX_APPS + AppDockPlacement.LIMIT) bitmaps.put(id, result); return result;
    }
    private Bitmap folderIcon(AppWorkspaceLayout.Folder folder, int side) {
        // Rasterize at the shared geometry's physical size; a fixed thumbnail loses member detail.
        Bitmap preview = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888); preview.setDensity(Bitmap.DENSITY_NONE); Canvas canvas = new Canvas(preview); Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        for (int i = 0; i < folder.members().size(); i++) { Bitmap icon = icon(folder.members().get(i)); if (icon != null) canvas.drawBitmap(icon, null, AppLauncherStyle.folderIconBounds(preview.getWidth(), i), paint); }
        return preview;
    }
    private Intent intent(String operation, String item) {
        Intent intent = new Intent().setData(new Uri.Builder().scheme("flipcover").authority("launcher-widget").appendPath(Integer.toString(widget)).appendPath(Integer.toString(display.getDisplayId())).appendPath(operation).appendPath(item == null ? "" : item).build())
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget).putExtra("display", display.getDisplayId()).putExtra("operation", operation);
        if (item != null) intent.putExtra("item", item); return intent;
    }
    static Intent itemIntent(int widget, int display, String item, boolean folder) {
        Uri data = new Uri.Builder().scheme("flipcover").authority("launcher-item")
                .appendPath(Integer.toString(widget)).appendPath(Integer.toString(display))
                .appendPath(folder ? "folder" : "launch").appendPath(item).build();
        return new Intent().setData(data).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget)
                .putExtra("display", display).putExtra("operation", folder ? "folder" : "launch")
                .putExtra("item", item);
    }
    static Intent templateIntent(int widget, int display) {
        // Leave data unset so the collection item's fill-in Intent can supply its
        // unique launcher-item URI. A pre-existing template data URI blocks that
        // fallback when Samsung's Subscreen host drops the fill-in extras.
        return new Intent().setIdentifier("launcher-template-" + widget + "-" + display)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget).putExtra("display", display);
    }
    private Intent templateIntent() {
        return templateIntent(widget, display.getDisplayId()).setClass(context, LauncherWidgetActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
    }
    private PendingIntent activityTemplate(Intent intent) {
        intent.setClass(context, LauncherWidgetActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        ActivityOptions options = ActivityOptions.makeBasic().setLaunchDisplayId(display.getDisplayId());
        if (Build.VERSION.SDK_INT >= 34) options.setPendingIntentCreatorBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE, options.toBundle());
    }
    private PendingIntent action(String operation, String item) {
        return PendingIntent.getBroadcast(context, 0, intent(operation, item).setClass(context, LauncherWidgetProvider.class).setAction(LauncherWidgetProvider.ACTION), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    private PendingIntent activity(String operation, String item) {
        Intent target = intent(operation, item).setClass(context, LauncherWidgetActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        ActivityOptions options = ActivityOptions.makeBasic().setLaunchDisplayId(display.getDisplayId());
        // Creator-side BAL opt-in is required from Android 14 onward; keep every
        // standalone item PendingIntent on the same policy as the former template.
        if (Build.VERSION.SDK_INT >= 34) options.setPendingIntentCreatorBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
        return PendingIntent.getActivity(context, 0, target, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE, options.toBundle());
    }
    @androidx.annotation.RequiresApi(31)
    private static void geometry(RemoteViews view, int id, float x, float y, float width, float height) {
        view.setViewLayoutWidth(id, width, TypedValue.COMPLEX_UNIT_DIP); view.setViewLayoutHeight(id, height, TypedValue.COMPLEX_UNIT_DIP);
        view.setViewLayoutMargin(id, RemoteViews.MARGIN_LEFT, x, TypedValue.COMPLEX_UNIT_DIP); view.setViewLayoutMargin(id, RemoteViews.MARGIN_TOP, y, TypedValue.COMPLEX_UNIT_DIP);
    }
}
