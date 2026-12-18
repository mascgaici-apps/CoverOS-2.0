package io.github.flipcover.controls;

import android.app.PendingIntent;
import android.app.ActivityOptions;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** Publishes a virtualized six-column app grid; icon rows are loaded on demand by the host. */
final class ShortcutCenterViews {
    private ShortcutCenterViews() { }

    static void refresh(Context context, int[] ids) {
        if (ids == null || ids.length == 0) return;
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        RemoteViews card = new RemoteViews(context.getPackageName(), R.layout.shortcut_center);
        Intent service = new Intent(context, ShortcutCenterService.class);
        card.setRemoteAdapter(R.id.shortcut_grid, service);
        card.setEmptyView(R.id.shortcut_grid, R.id.shortcut_empty);
        android.view.Display display = Displays.selected(context, new Prefs(context));
        android.os.Bundle options = display == null ? null
                : ActivityOptions.makeBasic().setLaunchDisplayId(display.getDisplayId()).toBundle();
        Intent launch = new Intent(context, ShortcutLaunchActivity.class);
        PendingIntent template = PendingIntent.getActivity(context, 0, launch,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE, options);
        card.setPendingIntentTemplate(R.id.shortcut_grid, template);
        manager.updateAppWidget(ids, card);
        manager.notifyAppWidgetViewDataChanged(ids, R.id.shortcut_grid);
    }
}
