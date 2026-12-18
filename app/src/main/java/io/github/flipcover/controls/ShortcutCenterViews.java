package io.github.flipcover.controls;

import android.app.PendingIntent;
import android.app.ActivityOptions;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.RemoteViews;

/** Publishes a virtualized six-column app grid; icon rows are loaded on demand by the host. */
final class ShortcutCenterViews {
    private ShortcutCenterViews() { }

    static void refresh(Context context, int[] ids) {
        if (ids == null || ids.length == 0) return;
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        android.view.Display display = Displays.selected(context, new Prefs(context));
        android.os.Bundle options = display == null ? null
                : ActivityOptions.makeBasic().setLaunchDisplayId(display.getDisplayId()).toBundle();
        for (int id : ids) {
            RemoteViews card = new RemoteViews(context.getPackageName(), R.layout.shortcut_center);
            Intent service = new Intent(context, ShortcutCenterService.class)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .setData(Uri.parse("shortcut-center://widget/" + id));
            card.setRemoteAdapter(R.id.shortcut_grid, service);
            card.setEmptyView(R.id.shortcut_grid, R.id.shortcut_empty);
            Intent launch = new Intent(context, ShortcutLaunchActivity.class)
                    .setAction(context.getPackageName() + ".SHORTCUT_LAUNCH." + id);
            PendingIntent template = PendingIntent.getActivity(context, id, launch,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE, options);
            card.setPendingIntentTemplate(R.id.shortcut_grid, template);
            manager.updateAppWidget(id, card);
            manager.notifyAppWidgetViewDataChanged(id, R.id.shortcut_grid);
        }
    }
}
