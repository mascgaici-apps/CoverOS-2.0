package io.github.flipcover.controls;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/** Aspect-preserving center-crop wallpaper for the app-hub surface. */
final class LauncherWallpaperDrawable extends Drawable {
    private final Bitmap bitmap;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Rect source = new Rect();
    private final RectF destination = new RectF();

    LauncherWallpaperDrawable(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) throw new IllegalArgumentException("壁纸图片不可用");
        this.bitmap = bitmap;
        source.set(0, 0, bitmap.getWidth(), bitmap.getHeight());
    }

    @Override public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty() || bitmap.isRecycled()) return;
        float scale = Math.max(bounds.width() / (float) bitmap.getWidth(), bounds.height() / (float) bitmap.getHeight());
        float width = bitmap.getWidth() * scale;
        float height = bitmap.getHeight() * scale;
        float left = bounds.centerX() - width / 2f;
        float top = bounds.centerY() - height / 2f;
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
