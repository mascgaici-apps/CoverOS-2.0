package io.github.flipcover.controls;

import android.app.PendingIntent;
import android.app.ActivityOptions;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.widget.RemoteViews;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Builds a fresh 6-column, vertically scrollable app grid without the old launcher widget stack. */
final class ShortcutCenterViews {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "shortcut-center-render");
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });
    private ShortcutCenterViews() { }

    static void refresh(Context context, int[] ids) {
        if (ids == null || ids.length == 0) return;
        int[] requested = ids.clone();
        Context app = context.getApplicationContext();
        WORKER.execute(() -> render(app, requested));
    }

    private static void render(Context context, int[] ids) {
        List<AppCatalogCache.Entry> entries;
        try { entries = CoverApp.catalog(context).entriesBlocking(); }
        catch (RuntimeException error) {
            publishError(context, ids, "应用列表暂时无法读取");
            return;
        }
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        android.view.Display selected = Displays.selected(context, new Prefs(context));
        android.os.Bundle launchOptions = selected == null ? null : ActivityOptions.makeBasic().setLaunchDisplayId(selected.getDisplayId()).toBundle();
        for (int id : ids) {
            RemoteViews card = new RemoteViews(context.getPackageName(), R.layout.shortcut_center);
            card.removeAllViews(R.id.shortcut_grid);
            int index = 0;
            while (index < entries.size()) {
                RemoteViews row = new RemoteViews(context.getPackageName(), R.layout.shortcut_center_row);
                for (int column = 0; column < 6 && index < entries.size(); column++, index++) {
                    AppCatalogCache.Entry entry = entries.get(index);
                    RemoteViews tile = new RemoteViews(context.getPackageName(), R.layout.shortcut_center_item);
                    tile.setImageViewBitmap(R.id.shortcut_icon, icon(context, entry.id()));
                    tile.setTextViewText(R.id.shortcut_label, entry.label());
                    Intent launch = new Intent(context, ShortcutLaunchActivity.class)
                            .putExtra(ShortcutLaunchActivity.EXTRA_APP_ID, entry.id())
                            .putExtra(ShortcutLaunchActivity.EXTRA_WIDGET_ID, id)
                            .setAction(context.getPackageName() + ".SHORTCUT." + id + "." + index);
                    PendingIntent pending = PendingIntent.getActivity(context, id * 4096 + index, launch,
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE, launchOptions);
                    tile.setOnClickPendingIntent(R.id.shortcut_tile, pending);
                    row.addView(R.id.shortcut_row, tile);
                }
                card.addView(R.id.shortcut_grid, row);
            }
            card.setViewVisibility(R.id.shortcut_empty, entries.isEmpty() ? android.view.View.VISIBLE : android.view.View.GONE);
            manager.updateAppWidget(id, card);
        }
    }

    private static Bitmap icon(Context context, String id) {
        Drawable drawable;
        try { drawable = ActionCatalog.loadIcon(context, id); }
        catch (RuntimeException error) { drawable = context.getDrawable(R.drawable.ic_ms_help); }
        int size = AppCatalogCache.ICON_SIZE;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        bitmap.setDensity(Bitmap.DENSITY_NONE);
        int width = Math.max(1, drawable.getIntrinsicWidth());
        int height = Math.max(1, drawable.getIntrinsicHeight());
        float scale = Math.min((float) size / width, (float) size / height);
        int fittedWidth = Math.max(1, Math.round(width * scale));
        int fittedHeight = Math.max(1, Math.round(height * scale));
        int left = (size - fittedWidth) / 2, top = (size - fittedHeight) / 2;
        drawable.setBounds(left, top, left + fittedWidth, top + fittedHeight);
        drawable.draw(new Canvas(bitmap));
        return bitmap;
    }

    private static void publishError(Context context, int[] ids, String message) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        for (int id : ids) {
            RemoteViews card = new RemoteViews(context.getPackageName(), R.layout.shortcut_center);
            card.setTextViewText(R.id.shortcut_empty, message);
            card.setViewVisibility(R.id.shortcut_empty, android.view.View.VISIBLE);
            manager.updateAppWidget(id, card);
        }
    }
}
