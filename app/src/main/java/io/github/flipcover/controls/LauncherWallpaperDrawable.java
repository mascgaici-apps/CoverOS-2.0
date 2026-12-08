package io.github.flipcover.controls;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/** Aspect-preserving, user-positioned cover-display wallpaper crop. */
final class LauncherWallpaperDrawable extends Drawable {
    private final Bitmap bitmap;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Rect source = new Rect();
    private final RectF destination = new RectF();
    private final float zoom, horizontal, vertical;

    LauncherWallpaperDrawable(Bitmap bitmap, float zoom, float horizontal, float vertical) {
        if (bitmap == null || bitmap.isRecycled()) throw new IllegalArgumentException("壁纸图片不可用");
        this.bitmap = bitmap;
        this.zoom = Math.max(1f, Math.min(2.5f, zoom));
        this.horizontal = Math.max(0f, Math.min(1f, horizontal));
        this.vertical = Math.max(0f, Math.min(1f, vertical));
        source.set(0, 0, bitmap.getWidth(), bitmap.getHeight());
    }

    @Override public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty() || bitmap.isRecycled()) return;
        // Cover the real available view bounds without ever changing the bitmap's aspect ratio.
        float scale = Math.max(bounds.width() / (float) bitmap.getWidth(), bounds.height() / (float) bitmap.getHeight()) * zoom;
        float width = bitmap.getWidth() * scale;
        float height = bitmap.getHeight() * scale;
        float left = bounds.left - Math.max(0f, width - bounds.width()) * horizontal;
        float top = bounds.top - Math.max(0f, height - bounds.height()) * vertical;
        destination.set(left, top, left + width, top + height);
        int save = canvas.save();
        canvas.clipRect(bounds);
        canvas.drawBitmap(bitmap, source, destination, paint);
        canvas.restoreToCount(save);
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(Math.max(0, Math.min(255, alpha))); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getIntrinsicWidth() { return bitmap.getWidth(); }
    @Override public int getIntrinsicHeight() { return bitmap.getHeight(); }
}
