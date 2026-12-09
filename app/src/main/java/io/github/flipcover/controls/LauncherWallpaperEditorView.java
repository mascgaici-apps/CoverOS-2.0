package io.github.flipcover.controls;

import android.content.Context;
import android.graphics.*;
import android.net.Uri;
import android.view.MotionEvent;
import android.view.View;

/** Direct-manipulation wallpaper crop editor: drag with one finger, pinch with two. */
final class LauncherWallpaperEditorView extends View {
    private final Prefs prefs;
    private Bitmap bitmap;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private float zoom, horizontal, vertical, lastX, lastY, pinchDistance;
    private boolean pinching;
    LauncherWallpaperEditorView(Context context, Prefs prefs) {
        super(context); this.prefs = prefs;
        zoom = Math.max(1f, Math.min(2.5f, prefs.data.getInt("launcher_wallpaper_zoom", 100) / 100f));
        horizontal = Math.max(0f, Math.min(1f, prefs.data.getInt("launcher_wallpaper_x", 50) / 100f));
        vertical = Math.max(0f, Math.min(1f, prefs.data.getInt("launcher_wallpaper_y", 50) / 100f));
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        String value = prefs.launcherWallpaperUri();
        if (!value.isEmpty() && !value.startsWith("coveros:")) try {
            Uri uri = Uri.parse(value);
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (java.io.InputStream stream = context.getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(stream, null, bounds);
            }
            int largest = Math.max(bounds.outWidth, bounds.outHeight);
            if (largest <= 0) throw new java.io.IOException("无法读取图片尺寸");
            int sample = 1;
            while (largest / sample > 2048) sample *= 2;
            BitmapFactory.Options decode = new BitmapFactory.Options();
            decode.inSampleSize = sample;
            decode.inPreferredConfig = Bitmap.Config.RGB_565;
            try (java.io.InputStream stream = context.getContentResolver().openInputStream(uri)) {
                bitmap = BitmapFactory.decodeStream(stream, null, decode);
            }
            if (bitmap == null) throw new java.io.IOException("无法解码壁纸图片");
        } catch (Exception ignored) { bitmap = null; }
        setContentDescription("壁纸预览；单指拖动图片，双指捏合缩放");
    }
    void resetPosition() { zoom = 1f; horizontal = vertical = .5f; save(); invalidate(); }
    private void save() {
        prefs.data.edit().putInt("launcher_wallpaper_zoom", Math.round(zoom * 100))
            .putInt("launcher_wallpaper_x", Math.round(horizontal * 100))
            .putInt("launcher_wallpaper_y", Math.round(vertical * 100)).apply();
    }
    private float distance(MotionEvent e) {
        float dx=e.getX(0)-e.getX(1), dy=e.getY(0)-e.getY(1);
        return (float)Math.hypot(dx,dy);
    }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawColor(0xff151922);
        if (bitmap == null || bitmap.isRecycled()) {
            paint.setColor(0xffc5ccd6); paint.setTextSize(14*getResources().getDisplayMetrics().density);
            canvas.drawText("先选择一张相册图片", 18*getResources().getDisplayMetrics().density, getHeight()/2f, paint);
            return;
        }
        float scale=Math.max(getWidth()/(float)bitmap.getWidth(),getHeight()/(float)bitmap.getHeight())*zoom;
        float w=bitmap.getWidth()*scale,h=bitmap.getHeight()*scale;
        float left=-(Math.max(0,w-getWidth())*horizontal),top=-(Math.max(0,h-getHeight())*vertical);
        canvas.save(); canvas.clipRect(0,0,getWidth(),getHeight());
        canvas.drawBitmap(bitmap,null,new RectF(left,top,left+w,top+h),paint); canvas.restore();
        paint.setColor(0x33000000); canvas.drawRect(0,0,getWidth(),getHeight(),paint);
        paint.setColor(0xfff5f7fa); paint.setTextSize(11*getResources().getDisplayMetrics().density);
        canvas.drawText("拖动调整位置 · 双指缩放",12*getResources().getDisplayMetrics().density,getHeight()-14*getResources().getDisplayMetrics().density,paint);
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        switch(e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> { lastX=e.getX(); lastY=e.getY(); pinching=false; return true; }
            case MotionEvent.ACTION_POINTER_DOWN -> { if(e.getPointerCount()>=2){pinchDistance=distance(e);pinching=true;} return true; }
            case MotionEvent.ACTION_MOVE -> {
                if(bitmap==null)return true;
                if(e.getPointerCount()>=2) {
                    float d=distance(e);
                    if(pinchDistance>0 && d>0) zoom=Math.max(1f,Math.min(2.5f,zoom*d/pinchDistance));
                    pinchDistance=d; pinching=true;
                } else if(!pinching) {
                    float scale=Math.max(getWidth()/(float)bitmap.getWidth(),getHeight()/(float)bitmap.getHeight())*zoom;
                    float overflowX=Math.max(1f,bitmap.getWidth()*scale-getWidth());
                    float overflowY=Math.max(1f,bitmap.getHeight()*scale-getHeight());
                    horizontal=Math.max(0f,Math.min(1f,horizontal-(e.getX()-lastX)/overflowX));
                    vertical=Math.max(0f,Math.min(1f,vertical-(e.getY()-lastY)/overflowY));
                }
                lastX=e.getX();lastY=e.getY();invalidate();return true;
            }
            case MotionEvent.ACTION_POINTER_UP -> {
                pinching=false; pinchDistance=0;
                int remaining = e.getActionIndex()==0 ? 1 : 0;
                if (e.getPointerCount()>1) { lastX=e.getX(remaining); lastY=e.getY(remaining); }
                return true;
            }
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { save();pinching=false;performClick();return true; }
        }
        return true;
    }
    @Override public boolean performClick(){super.performClick();return true;}
}