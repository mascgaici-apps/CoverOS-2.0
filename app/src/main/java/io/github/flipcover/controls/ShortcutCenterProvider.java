package io.github.flipcover.controls;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.os.Bundle;

/** Independent Samsung cover-screen app shortcut center. */
public final class ShortcutCenterProvider extends AppWidgetProvider {
    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        ShortcutCenterViews.refresh(context, ids);
    }
    @Override public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
        ShortcutCenterViews.refresh(context, new int[]{id});
    }
}
