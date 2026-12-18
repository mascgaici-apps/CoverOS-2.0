package io.github.flipcover.controls;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;
import java.util.List;

/** Supplies virtualized app tiles so the cover widget only materializes visible rows. */
public final class ShortcutCenterService extends RemoteViewsService {
    @Override public RemoteViewsFactory onGetViewFactory(Intent intent) {
        return new Factory(getApplicationContext());
    }

    private static final class Factory implements RemoteViewsFactory {
        private final Context context;
        private List<AppCatalogCache.Entry> entries = List.of();

        Factory(Context context) { this.context = context; }

        @Override public void onCreate() { }
        @Override public void onDataSetChanged() {
            entries = CoverApp.catalog(context).entriesBlocking();
        }
        @Override public void onDestroy() { entries = List.of(); }
        @Override public int getCount() { return entries.size(); }
        @Override public RemoteViews getViewAt(int position) {
            if (position < 0 || position >= entries.size()) return null;
            AppCatalogCache.Entry entry = entries.get(position);
            RemoteViews tile = new RemoteViews(context.getPackageName(), R.layout.shortcut_center_item);
            tile.setImageViewBitmap(R.id.shortcut_icon, icon(entry.id()));
            tile.setTextViewText(R.id.shortcut_label, entry.label());
            Intent fill = new Intent().putExtra(ShortcutLaunchActivity.EXTRA_APP_ID, entry.id());
            tile.setOnClickFillInIntent(R.id.shortcut_tile, fill);
            return tile;
        }
        private Bitmap icon(String id) {
            Drawable drawable = ActionCatalog.icon(context, id);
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
        @Override public RemoteViews getLoadingView() { return new RemoteViews(context.getPackageName(), R.layout.shortcut_center_item); }
        @Override public int getViewTypeCount() { return 1; }
        @Override public long getItemId(int position) { return entries.get(position).id().hashCode(); }
        @Override public boolean hasStableIds() { return true; }
    }
}
